import struct, sys
sys.path.insert(0, sys.argv[1])
from dexlib import uleb, strs
want = set(sys.argv[3].split(','))
b = open(sys.argv[2], 'rb').read(); S = strs(b)
tn, to = struct.unpack_from('<II', b, 0x40); types = [S[struct.unpack_from('<I', b, to+4*i)[0]] for i in range(tn)]
mn, mo = struct.unpack_from('<II', b, 0x58); meth = []
for i in range(mn):
    c, p, nm = struct.unpack_from('<HHI', b, mo + 8*i); meth.append((types[c], S[nm]))
cn, co = struct.unpack_from('<II', b, 0x60)
for i in range(cn):
    cls, _, sup, _, src, _, cdo, _ = struct.unpack_from('<8I', b, co + 32*i)
    if types[cls] not in want or not cdo: continue
    print('==', types[cls], 'super', types[sup] if sup != 0xffffffff else '-', 'src', S[src] if src != 0xffffffff else '-')
    o = cdo; sf, o = uleb(b, o); inf, o = uleb(b, o); dm, o = uleb(b, o); vm, o = uleb(b, o)
    for _ in range(sf + inf): _, o = uleb(b, o); _, o = uleb(b, o)
    seen = set(); calls = set()
    for k in range(dm + vm):
        _, o = uleb(b, o); _, o = uleb(b, o); code, o = uleb(b, o)
        if not code: continue
        ins = struct.unpack_from('<I', b, code + 12)[0]; cb = code + 16
        for j in range(ins - 1):
            op = b[cb + 2*j]
            if op == 0x1a: seen.add(S[struct.unpack_from('<H', b, cb + 2*j + 2)[0]])
            if 0x6e <= op <= 0x72: 
                m = meth[struct.unpack_from('<H', b, cb + 2*j + 2)[0]]
                if not m[0].startswith('L') or 'android' in m[0] or 'java' in m[0]: calls.add(m[0].split('/')[-1] + m[1])
    print('  strings:', sorted(seen)[40:]); print('  calls:', [])
