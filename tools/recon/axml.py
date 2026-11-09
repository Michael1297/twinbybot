"""Minimal binary AndroidXML + resources.arsc decoder.

Usage: axml.py resources.arsc file.xml [file.xml...]
Prints the element tree with attributes; @0x7f... references are resolved to type/name, and @string ones to their
default value.
"""
import struct
import sys
ANY_LANG = False


def string_pool(data, off):
    _, hsize, size = struct.unpack_from("<HHI", data, off)
    count, style_count, flags, strings_start, _ = struct.unpack_from("<IIIII", data, off + 8)
    utf8 = flags & 0x100
    offsets = struct.unpack_from("<%dI" % count, data, off + hsize)
    out = []
    base = off + strings_start
    for o in offsets:
        p = base + o
        if utf8:
            n = data[p]
            p += 2 if n & 0x80 else 1
            n = data[p]
            if n & 0x80:
                n = ((n & 0x7F) << 8) | data[p + 1]
                p += 2
            else:
                p += 1
            out.append(data[p:p + n].decode("utf-8", "replace"))
        else:
            n = struct.unpack_from("<H", data, p)[0]
            p += 2
            if n & 0x8000:
                n = ((n & 0x7FFF) << 16) | struct.unpack_from("<H", data, p)[0]
                p += 2
            out.append(data[p:p + 2 * n].decode("utf-16le", "replace"))
    return out


def arsc(path):
    """Returns ({resid: 'type/name'}, {resid: default string value})."""
    data = open(path, "rb").read()
    names, values = {}, {}
    _, hsize, size = struct.unpack_from("<HHI", data, 0)
    off = hsize
    global_strings = None
    while off < len(data):
        ctype, chsize, csize = struct.unpack_from("<HHI", data, off)
        if ctype == 0x0001:
            global_strings = string_pool(data, off)
        elif ctype == 0x0200:
            pkg_id = struct.unpack_from("<I", data, off + 8)[0]
            type_strings_off, _, key_strings_off = struct.unpack_from("<III", data, off + 268)
            types = string_pool(data, off + type_strings_off)
            keys = string_pool(data, off + key_strings_off)
            p = off + chsize
            while p < off + csize:
                t, th, ts = struct.unpack_from("<HHI", data, p)
                if t == 0x0201:  # type chunk
                    type_id = data[p + 8]
                    flags = data[p + 9]
                    count, entries_start = struct.unpack_from("<II", data, p + 12)
                    config_size = struct.unpack_from("<I", data, p + 20)[0]
                    # language is at config+8 (2 bytes)
                    lang = data[p + 20 + 8:p + 20 + 10]
                    default = lang == b"\x00\x00" or ANY_LANG
                    if flags & 0x01:  # sparse
                        entries = [struct.unpack_from("<HH", data, p + th + 4 * i) for i in range(count)]
                        entries = [(idx, o * 4) for idx, o in entries]
                    elif flags & 0x02:  # offset16
                        entries = []
                        for i in range(count):
                            o = struct.unpack_from("<H", data, p + th + 2 * i)[0]
                            entries.append((i, 0xFFFFFFFF if o == 0xFFFF else o * 4))
                    else:
                        entries = [(i, struct.unpack_from("<I", data, p + th + 4 * i)[0]) for i in range(count)]
                    for idx, eo in entries:
                        if eo == 0xFFFFFFFF:
                            continue
                        e = p + entries_start + eo
                        esize, eflags = struct.unpack_from("<HH", data, e)
                        if eflags & 0x10:  # compact
                            key = esize
                            resid = (pkg_id << 24) | (type_id << 16) | idx
                            names[resid] = types[type_id - 1] + "/" + keys[key]
                            continue
                        key = struct.unpack_from("<I", data, e + 4)[0]
                        resid = (pkg_id << 24) | (type_id << 16) | idx
                        names[resid] = types[type_id - 1] + "/" + keys[key]
                        if not eflags & 0x01 and default and types[type_id - 1] == "string":
                            vtype = data[e + 8 + 3]
                            vdata = struct.unpack_from("<I", data, e + 8 + 4)[0]
                            if vtype == 0x03 and global_strings:
                                values[resid] = global_strings[vdata]
                p += ts
        off += csize
    return names, values


def fmt(vtype, vdata, raw, strings, names, values):
    if raw != 0xFFFFFFFF:
        return repr(strings[raw])
    if vtype in (0x01, 0x02):
        n = names.get(vdata, "0x%08x" % vdata)
        v = values.get(vdata)
        return ("@" if vtype == 1 else "?") + n + (" = %r" % v if v is not None else "")
    if vtype == 0x12:
        return "true" if vdata else "false"
    if vtype == 0x10:
        return str(struct.unpack("<i", struct.pack("<I", vdata))[0])
    if vtype == 0x11:
        return "0x%x" % vdata
    if vtype == 0x05:
        units = ["px", "dp", "sp", "pt", "in", "mm"]
        mant = vdata >> 8
        radix = (vdata >> 4) & 3
        val = mant * [1, 1 / 128, 1 / 32768, 1 / 8388608][radix]
        return "%g%s" % (val, units[vdata & 0xF] if (vdata & 0xF) < 6 else "?")
    if vtype in (0x1C, 0x1D):
        return "#%08x" % vdata
    if vtype == 0x04:
        return str(struct.unpack("<f", struct.pack("<I", vdata))[0])
    return "t%x:0x%x" % (vtype, vdata)


def dump(path, names, values):
    data = open(path, "rb").read()
    off = 8
    strings = []
    resmap = []
    depth = 0
    while off < len(data):
        ctype, chsize, csize = struct.unpack_from("<HHI", data, off)
        if ctype == 0x0001:
            strings = string_pool(data, off)
        elif ctype == 0x0180:
            resmap = struct.unpack_from("<%dI" % ((csize - 8) // 4), data, off + 8)
        elif ctype == 0x0102:
            ns, name, astart, asize, acount = struct.unpack_from("<IIHHH", data, off + 16)
            attrs = []
            for i in range(acount):
                a = off + 16 + astart + i * asize
                ans, aname, araw, _, _, vtype, vdata = struct.unpack_from("<IIIHBBI", data, a)
                an = strings[aname] if aname < len(strings) else "?"
                attrs.append("%s=%s" % (an, fmt(vtype, vdata, araw, strings, names, values)))
            print("  " * depth + "<" + strings[name] + " " + " ".join(attrs) + ">")
            depth += 1
        elif ctype == 0x0103:
            depth -= 1
        off += csize


if __name__ == "__main__":
    names, values = arsc(sys.argv[1])
    for f in sys.argv[2:]:
        print("=== " + f.replace("\\", "/").split("/")[-1])
        dump(f, names, values)
