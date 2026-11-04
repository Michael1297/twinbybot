import re, sys
data = open(sys.argv[1], 'rb').read()
out = open(sys.argv[2], 'w', encoding='utf-8')
for m in re.finditer(rb'[\x20-\x7e]{4,}', data):
    out.write(m.group().decode('ascii') + '\n')
# UTF-16LE strings with Cyrillic (Dart TwoByteString)
for m in re.finditer(rb'(?:[\x20-\x7e\x00-\xff][\x00\x04]){4,}', data):
    try:
        s = m.group().decode('utf-16le')
    except Exception:
        continue
    if re.search('[А-Яа-яЁё]', s):
        out.write('U16:' + s + '\n')
