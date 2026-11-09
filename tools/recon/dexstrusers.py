"""Classes whose code loads given string constants (const-string).

Usage: python dexstrusers.py <recon dir> classes.dex "android.widget.TextView,android.widget.Button"
"""
import struct
import sys

sys.path.insert(0, sys.argv[1])
from dexlib import uleb, strs  # noqa: E402

want = sys.argv[3].split(',')
b = open(sys.argv[2], 'rb').read()
S = strs(b)
ids = {i for i, s in enumerate(S) if s in want}
tn, to = struct.unpack_from('<II', b, 0x40)
types = [S[struct.unpack_from('<I', b, to + 4 * i)[0]] for i in range(tn)]
cn, co = struct.unpack_from('<II', b, 0x60)
for i in range(cn):
    cls, _, _, _, _, _, cdo, _ = struct.unpack_from('<8I', b, co + 32 * i)
    if not cdo:
        continue
    o = cdo
    sf, o = uleb(b, o)
    inf, o = uleb(b, o)
    dm, o = uleb(b, o)
    vm, o = uleb(b, o)
    for _ in range(sf + inf):
        _, o = uleb(b, o)
        _, o = uleb(b, o)
    found = set()
    for _ in range(dm + vm):
        _, o = uleb(b, o)
        _, o = uleb(b, o)
        code, o = uleb(b, o)
        if not code:
            continue
        ins = struct.unpack_from('<I', b, code + 12)[0]
        cb = code + 16
        j = 0
        while j < ins:
            op = b[cb + 2 * j]
            if op == 0x1a and struct.unpack_from('<H', b, cb + 2 * j + 2)[0] in ids:
                found.add(S[struct.unpack_from('<H', b, cb + 2 * j + 2)[0]])
            j += 1
    if found:
        print(types[cls], sorted(found))
