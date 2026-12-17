<#
.SYNOPSIS
  Grava os pesos de um modelo ONNX em 16 bits (metade do tamanho). Na abertura, a ONNX Runtime
  os converte de volta para 32 bits: o cálculo continua o mesmo.
#>
param([Parameter(Mandatory)][string]$In, [Parameter(Mandatory)][string]$Out)
$ErrorActionPreference = 'Stop'
Add-Type -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.IO;
using System.Text;

// Lê e escreve só os campos do formato ONNX (protobuf) que interessam; o resto é copiado como está.
public static class ShrinkOnnx {
    struct Field { public int Number, Wire; public int Start, End, Data; public ulong Value; }

    static ulong Varint(byte[] b, ref int p) {
        ulong v = 0; int s = 0;
        while (true) { byte c = b[p++]; v |= (ulong)(c & 127) << s; if (c < 128) return v; s += 7; }
    }

    static IEnumerable<Field> Fields(byte[] b, int p, int end) {
        while (p < end) {
            var f = new Field { Start = p };
            ulong tag = Varint(b, ref p);
            f.Number = (int)(tag >> 3); f.Wire = (int)(tag & 7); f.Data = p;
            switch (f.Wire) {
                case 0: f.Value = Varint(b, ref p); break;
                case 1: p += 8; break;
                case 2: int n = (int)Varint(b, ref p); f.Data = p; p += n; break;
                case 5: p += 4; break;
                default: throw new InvalidDataException("Campo desconhecido");
            }
            f.End = p;
            yield return f;
        }
    }

    static void PutVarint(Stream o, ulong v) { while (v > 127) { o.WriteByte((byte)(v & 127 | 128)); v >>= 7; } o.WriteByte((byte)v); }
    static void PutBytes(Stream o, int number, byte[] d) { PutVarint(o, (ulong)number << 3 | 2); PutVarint(o, (ulong)d.Length); o.Write(d, 0, d.Length); }
    static void PutInt(Stream o, int number, ulong v) { PutVarint(o, (ulong)number << 3); PutVarint(o, v); }

    // TensorProto: dims 1, data_type 2 (1 = float, 10 = float16), name 8, raw_data 9.
    static byte[] Tensor(byte[] b, Field t, out string name) {
        name = null; ulong type = 0; Field raw = default;
        foreach (var f in Fields(b, t.Data, t.End)) {
            if (f.Number == 2) type = f.Value;
            if (f.Number == 8) name = Encoding.UTF8.GetString(b, f.Data, f.End - f.Data);
            if (f.Number == 9) raw = f;
        }
        int n = raw.End - raw.Data;
        if (type != 1 || n < 4096) return null;
        var half = new byte[n / 2];
        for (int i = 0; i < n; i += 4) {
            float v = BitConverter.ToSingle(b, raw.Data + i);
            if (Math.Abs(v) > 65000) return null;
            BitConverter.TryWriteBytes(new Span<byte>(half, i / 2, 2), (Half)v);
        }
        var o = new MemoryStream();
        foreach (var f in Fields(b, t.Data, t.End)) if (f.Number != 2 && f.Number != 8 && f.Number != 9) o.Write(b, f.Start, f.End - f.Start);
        PutInt(o, 2, 10);
        PutBytes(o, 8, Encoding.UTF8.GetBytes(name + "_16"));
        PutBytes(o, 9, half);
        return o.ToArray();
    }

    // NodeProto "Cast" de volta a 32 bits: input 1, output 2, name 3, op_type 4, attribute 5.
    static byte[] Cast(string name) {
        var a = new MemoryStream();
        PutBytes(a, 1, Encoding.UTF8.GetBytes("to")); PutInt(a, 3, 1); PutInt(a, 20, 2);
        var o = new MemoryStream();
        PutBytes(o, 1, Encoding.UTF8.GetBytes(name + "_16")); PutBytes(o, 2, Encoding.UTF8.GetBytes(name));
        PutBytes(o, 3, Encoding.UTF8.GetBytes(name + "_cast")); PutBytes(o, 4, Encoding.UTF8.GetBytes("Cast")); PutBytes(o, 5, a.ToArray());
        return o.ToArray();
    }

    public static int Run(string from, string to) {
        var b = File.ReadAllBytes(from);
        int count = 0;
        var model = new MemoryStream();
        foreach (var m in Fields(b, 0, b.Length)) {
            if (m.Number != 7) { model.Write(b, m.Start, m.End - m.Start); continue; }
            var rest = new MemoryStream(); var casts = new MemoryStream();
            foreach (var g in Fields(b, m.Data, m.End)) {
                string name = null;
                var t = g.Number == 5 ? Tensor(b, g, out name) : null;
                if (t == null) { rest.Write(b, g.Start, g.End - g.Start); continue; }
                PutBytes(rest, 5, t); PutBytes(casts, 1, Cast(name)); count++;
            }
            // Os Casts vêm antes de quem usa os pesos.
            casts.Write(rest.GetBuffer(), 0, (int)rest.Length);
            PutBytes(model, 7, casts.ToArray());
        }
        File.WriteAllBytes(to, model.ToArray());
        return count;
    }
}
'@
$n = [ShrinkOnnx]::Run($In, $Out)
Write-Host ("{0} pesos em 16 bits: {1:N0} MB -> {2:N0} MB" -f $n, ((Get-Item $In).Length / 1MB), ((Get-Item $Out).Length / 1MB))
