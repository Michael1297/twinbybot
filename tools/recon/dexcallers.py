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
targets = set(sys.argv[2].split(','))
for path in sys.argv[3:]:
    b = open(path, 'rb').read(); S = strs(b)
    tn, to = struct.unpack_from('<II', b, 0x40); types = [S[struct.unpack_from('<I', b, to+4*i)[0]] for i in range(tn)]
    mn, mo = struct.unpack_from('<II', b, 0x58)
    meth = []
    for i in range(mn):
        c, p, nm = struct.unpack_from('<HHI', b, mo + 8*i); meth.append((types[c], S[nm]))
    want = {i for i, (c, n) in enumerate(meth) if n in targets}
    if not want: continue
    cn, co = struct.unpack_from('<II', b, 0x60)
    for i in range(cn):
        cls, _, _, _, _, _, cdo, _ = struct.unpack_from('<8I', b, co + 32*i)
        if not cdo: continue
        o = cdo; sf, o = uleb(b, o); inf, o = uleb(b, o); dm, o = uleb(b, o); vm, o = uleb(b, o)
        for _ in range(sf + inf): _, o = uleb(b, o); _, o = uleb(b, o)
        midx = 0
        for k in range(dm + vm):
            if k == dm: midx = 0
            d, o = uleb(b, o); midx += d; _, o = uleb(b, o); code, o = uleb(b, o)
            if not code: continue
            ins = struct.unpack_from('<I', b, code + 12)[0]; cb = code + 16
            for j in range(ins):
                op = b[cb + 2*j]
                if 0x6e <= op <= 0x72 or 0x74 <= op <= 0x78:
                    if j + 1 < ins and struct.unpack_from('<H', b, cb + 2*j + 2)[0] in want:
                        tm = meth[struct.unpack_from('<H', b, cb + 2*j + 2)[0]]
                        print(path.split('/')[-1], types[cls], meth[midx][1], '->', tm[1])
