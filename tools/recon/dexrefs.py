import struct, sys
sys.path.insert(0, sys.argv[1]); from dexlib import uleb, strs
target = sys.argv[2]
for path in sys.argv[3:]:
    b = open(path, 'rb').read(); S = strs(b)
    tn, to = struct.unpack_from('<II', b, 0x40); types = [S[struct.unpack_from('<I', b, to+4*i)[0]] for i in range(tn)]
    mn, mo = struct.unpack_from('<II', b, 0x58); meth = []
    for i in range(mn):
        c, p, nm = struct.unpack_from('<HHI', b, mo + 8*i); meth.append((types[c], S[nm]))
    want = {i for i, (c, n) in enumerate(meth) if c == target}
    if not want: continue
    cn, co = struct.unpack_from('<II', b, 0x60)
    for i in range(cn):
        cls, _, _, _, _, _, cdo, _ = struct.unpack_from('<8I', b, co + 32*i)
        if not cdo or types[cls] == target: continue
        o = cdo; sf, o = uleb(b, o); inf, o = uleb(b, o); dm, o = uleb(b, o); vm, o = uleb(b, o)
        for _ in range(sf + inf): _, o = uleb(b, o); _, o = uleb(b, o)
        midx = 0; hits = set(); strs_ = set()
        for k in range(dm + vm):
            if k == dm: midx = 0
            d, o = uleb(b, o); midx += d; _, o = uleb(b, o); code, o = uleb(b, o)
            if not code: continue
            ins = struct.unpack_from('<I', b, code + 12)[0]; cb = code + 16
            for j in range(ins - 1):
                op = b[cb + 2*j]; arg = struct.unpack_from('<H', b, cb + 2*j + 2)[0]
                if op == 0x1a and arg < len(S): strs_.add(S[arg])
                if (0x6e <= op <= 0x72 or 0x74 <= op <= 0x78) and arg in want: hits.add(meth[midx][1] + '->' + meth[arg][1])
        if hits: print(path.split('/')[-1], types[cls], sorted(hits)); print('   strings:', sorted(strs_)[60:])
