import sys
import struct, sys
sys.stdout.reconfigure(encoding="utf-8")
sys.path.insert(0, sys.argv[1]); from dexlib import uleb, strs
prefix = sys.argv[3]
b = open(sys.argv[2], 'rb').read(); S = strs(b)
tn, to = struct.unpack_from('<II', b, 0x40); types = [S[struct.unpack_from('<I', b, to+4*i)[0]] for i in range(tn)]
mn, mo = struct.unpack_from('<II', b, 0x58); meth = []
for i in range(mn):
    c, p, nm = struct.unpack_from('<HHI', b, mo + 8*i); meth.append((types[c], S[nm]))
cn, co = struct.unpack_from('<II', b, 0x60)
for i in range(cn):
    cls, _, sup, ifo, _, _, cdo, _ = struct.unpack_from('<8I', b, co + 32*i)
    if not types[cls].startswith(prefix) or not cdo: continue
    o = cdo; sf, o = uleb(b, o); inf, o = uleb(b, o); dm, o = uleb(b, o); vm, o = uleb(b, o)
    for _ in range(sf + inf): _, o = uleb(b, o); _, o = uleb(b, o)
    ss = set(); api = set()
    for k in range(dm + vm):
        _, o = uleb(b, o); _, o = uleb(b, o); code, o = uleb(b, o)
        if not code: continue
        ins = struct.unpack_from('<I', b, code + 12)[0]; cb = code + 16
        for j in range(ins - 1):
            op = b[cb + 2*j]; arg = struct.unpack_from('<H', b, cb + 2*j + 2)[0]
            if op == 0x1a and arg < len(S): ss.add(S[arg])
            if (0x6e <= op <= 0x72) and arg < len(meth) and meth[arg][0].startswith(('Landroid/view/','Landroid/hardware/','Landroid/accessibilityservice/')) : api.add(meth[arg][0].split('/')[-1] + meth[arg][1])
    if ss or api: print(types[cls], '| super', types[sup], '\n  S:', sorted(ss)[:45], '\n  A:', sorted(api)[:30])
