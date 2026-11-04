import struct, sys
def uleb(b, o):
    r = s = 0
    while True:
        x = b[o]; o += 1; r |= (x & 0x7f) << s; s += 7
        if x < 0x80: return r, o
def strs(b):
    n, off = struct.unpack_from('<II', b, 0x38)
    out = []
    for i in range(n):
        so = struct.unpack_from('<I', b, off + 4*i)[0]
        _, p = uleb(b, so); e = b.index(0, p)
        out.append(b[p:e].decode('utf-8', 'replace'))
    return out
