#!/usr/bin/env python3
"""Compile the app's manifest and resources into a resource APK without aapt2 (host UI harness only).

The real APK is built by tooling/build_apk.py with aapt2 from the Android SDK build tools, which
a cloud session cannot download. Robolectric needs the same three things aapt2 would produce: a
binary AndroidManifest.xml, a resources.arsc table and binary XML for file resources, packed in
one archive together with the assets. This tool writes them directly in the documented
frameworks/base ResourceTypes.h formats, laid out the way aapt2 lays them out.

It is deliberately small and fails closed. It supports exactly what the app has today:
  - AndroidManifest.xml and res/<type>/*.xml files (default configuration only),
  - <style> resources in res/values/*.xml,
  - android: attributes listed in FORMATS below.
Anything else (a qualified folder such as values-night, an unlisted attribute, another value
type) stops with a message that names what to add here. Nothing is ever guessed.

The output is never shipped: the APK that reaches a phone always comes from aapt2 in GitHub Actions.
"""
import argparse
import struct
import sys
import zipfile
from pathlib import Path
from xml.parsers import expat

ANDROID_NS = 'http://schemas.android.com/apk/res/android'
APP_PACKAGE_ID = 0x7f

# Res_value.dataType
TYPE_REFERENCE, TYPE_STRING, TYPE_FLOAT, TYPE_DIMENSION = 0x01, 0x03, 0x04, 0x05
TYPE_INT_DEC, TYPE_INT_HEX, TYPE_INT_BOOLEAN = 0x10, 0x11, 0x12
TYPE_COLOR_ARGB8, TYPE_COLOR_RGB8, TYPE_COLOR_ARGB4, TYPE_COLOR_RGB4 = 0x1c, 0x1d, 0x1e, 0x1f
NO_INDEX = 0xffffffff

# Formats of the android: attributes this app uses, copied from the platform's attrs.xml and
# attrs_manifest.xml. aapt2 reads them from the SDK; this tool carries only the ones it needs.
FORMATS = {
    # AndroidManifest.xml
    'versionCode': 'integer', 'versionName': 'string',
    'minSdkVersion': 'integer|string', 'targetSdkVersion': 'integer|string',
    'name': 'string', 'label': 'reference|string', 'theme': 'reference', 'icon': 'reference',
    'allowBackup': 'boolean', 'supportsRtl': 'boolean', 'extractNativeLibs': 'boolean', 'exported': 'boolean',
    'configChanges': 'flags', 'windowSoftInputMode': 'flags',
    # res/values/styles.xml
    'fontFamily': 'string', 'colorAccent': 'color', 'statusBarColor': 'color', 'navigationBarColor': 'color',
    'windowLightStatusBar': 'boolean', 'windowLightNavigationBar': 'boolean', 'windowActionModeOverlay': 'boolean',
    'windowBackground': 'reference|color',
    # res/drawable/*.xml (vector)
    'width': 'dimension', 'height': 'dimension', 'viewportWidth': 'float', 'viewportHeight': 'float',
    'fillColor': 'reference|color', 'pathData': 'string',
}
FLAGS = {
    'configChanges': {
        'mcc': 0x0001, 'mnc': 0x0002, 'locale': 0x0004, 'touchscreen': 0x0008, 'keyboard': 0x0010,
        'keyboardHidden': 0x0020, 'navigation': 0x0040, 'orientation': 0x0080, 'screenLayout': 0x0100,
        'uiMode': 0x0200, 'screenSize': 0x0400, 'smallestScreenSize': 0x0800, 'density': 0x1000,
        'layoutDirection': 0x2000, 'colorMode': 0x4000, 'grammaticalGender': 0x8000,
        'fontWeightAdjustment': 0x10000000, 'fontScale': 0x40000000,
    },
    'windowSoftInputMode': {
        'stateUnspecified': 0, 'stateUnchanged': 1, 'stateHidden': 2, 'stateAlwaysHidden': 3,
        'stateVisible': 4, 'stateAlwaysVisible': 5,
        'adjustUnspecified': 0x00, 'adjustResize': 0x10, 'adjustPan': 0x20, 'adjustNothing': 0x30,
    },
}
# Manifest elements whose android:name is a class name; aapt2 writes these fully qualified.
CLASS_ELEMENTS = {'application', 'activity', 'activity-alias', 'service', 'receiver', 'provider', 'instrumentation'}
UNITS = {'px': 0, 'dip': 1, 'dp': 1, 'sp': 2, 'pt': 3, 'in': 4, 'mm': 5}


class Unsupported(Exception):
    pass


def class_int_constants(data):
    """The static int constants of one compiled class, by field name (for android.R$attr and R$style)."""
    if struct.unpack_from('>I', data, 0)[0] != 0xCAFEBABE:
        raise ValueError('Not a class file')
    count = struct.unpack_from('>H', data, 8)[0]
    pool, pos, i = [None] * count, 10, 1
    while i < count:
        tag = data[pos]
        if tag == 1:
            n = struct.unpack_from('>H', data, pos + 1)[0]
            pool[i] = data[pos + 3:pos + 3 + n].decode('utf-8', 'replace')
            pos += 3 + n
        elif tag == 3:
            pool[i] = struct.unpack_from('>I', data, pos + 1)[0]
            pos += 5
        elif tag == 4:
            pos += 5
        elif tag in (5, 6):
            pos += 9
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            pos += 3
        elif tag in (9, 10, 11, 12, 17, 18):
            pos += 5
        elif tag == 15:
            pos += 4
        else:
            raise ValueError('Unknown constant pool tag %d' % tag)
        i += 1
    pos += 6
    pos += 2 + 2 * struct.unpack_from('>H', data, pos)[0]
    fields = struct.unpack_from('>H', data, pos)[0]
    pos += 2
    out = {}
    for _ in range(fields):
        _, name, descriptor, attributes = struct.unpack_from('>HHHH', data, pos)
        pos += 8
        for _ in range(attributes):
            attribute, length = struct.unpack_from('>HI', data, pos)
            pos += 6
            if pool[attribute] == 'ConstantValue' and pool[descriptor] == 'I':
                out[pool[name]] = pool[struct.unpack_from('>H', data, pos)[0]]
            pos += length
    return out


class Framework:
    """Resource identifiers of the platform, read from the android.R classes of the framework jar."""

    def __init__(self, jar):
        self.tables = {}
        with zipfile.ZipFile(jar) as archive:
            for kind in ('attr', 'style'):
                self.tables[kind] = class_int_constants(archive.read('android/R$%s.class' % kind))

    def identifier(self, kind, name):
        table = self.tables.get(kind)
        if table is None:
            raise Unsupported('android:%s/%s: only android attr and style references are supported' % (kind, name))
        value = table.get(name.replace('.', '_'))
        if value is None:
            raise Unsupported('android:%s/%s is not a public platform resource' % (kind, name))
        return value


class StringPool:
    """A ResStringPool. Entries are keyed by text and context, as aapt2 keys attribute names by resource id."""

    def __init__(self, utf8):
        self.utf8, self.keys, self.texts = utf8, {}, []

    def add(self, text, context=None):
        key = (text, context)
        if key not in self.keys:
            self.keys[key] = len(self.texts)
            self.texts.append(text)
        return self.keys[key]

    @staticmethod
    def _length8(n):
        return bytes([n]) if n < 0x80 else bytes([(n >> 8) | 0x80, n & 0xff])

    @staticmethod
    def _length16(n):
        return struct.pack('<H', n) if n < 0x8000 else struct.pack('<HH', (n >> 16) | 0x8000, n & 0xffff)

    def chunk(self):
        offsets, data = [], bytearray()
        for text in self.texts:
            offsets.append(len(data))
            units = len(text.encode('utf-16-le')) // 2
            if self.utf8:
                encoded = text.encode('utf-8')
                if units > 0x7fff or len(encoded) > 0x7fff:
                    raise Unsupported('String too long for a UTF-8 pool')
                data += self._length8(units) + self._length8(len(encoded)) + encoded + b'\0'
            else:
                data += self._length16(units) + text.encode('utf-16-le') + b'\0\0'
        data += b'\0' * (-len(data) % 4)
        header = 28
        start = header + 4 * len(offsets)
        return (struct.pack('<HHIIIIII', 0x0001, header, start + len(data), len(offsets), 0,
                            0x100 if self.utf8 else 0, start, 0)
                + b''.join(struct.pack('<I', o) for o in offsets) + bytes(data))


def complex_value(number, unit):
    """Res_value complex encoding of a dimension, as ResTable::stringToFloat computes it."""
    negative, bits = number < 0, int(abs(number) * (1 << 23) + 0.5)
    if bits & 0x7fffff == 0:
        radix, shift = 0, 23
    elif bits & 0xffffffffff800000 == 0:
        radix, shift = 3, 0
    elif bits & 0xffffffff80000000 == 0:
        radix, shift = 2, 8
    elif bits & 0xffffff8000000000 == 0:
        radix, shift = 1, 16
    else:
        radix, shift = 0, 23
    mantissa = (bits >> shift) & 0xffffff
    if negative:
        mantissa = (-mantissa) & 0xffffff
    return unit | (radix << 4) | (mantissa << 8)


def parse_color(text):
    digits = text[1:]
    if not digits or any(c not in '0123456789abcdefABCDEF' for c in digits):
        return None
    if len(digits) == 3:
        return TYPE_COLOR_RGB4, 0xff000000 | int(''.join(c * 2 for c in digits), 16)
    if len(digits) == 4:
        return TYPE_COLOR_ARGB4, int(''.join(c * 2 for c in digits), 16)
    if len(digits) == 6:
        return TYPE_COLOR_RGB8, 0xff000000 | int(digits, 16)
    if len(digits) == 8:
        return TYPE_COLOR_ARGB8, int(digits, 16)
    return None


def parse_number(text):
    """A float with an optional unit, as (value, unit or None), or None."""
    for suffix in sorted(UNITS, key=len, reverse=True):
        if text.endswith(suffix):
            try:
                return float(text[:-len(suffix)]), UNITS[suffix]
            except ValueError:
                return None
    try:
        return float(text), None
    except ValueError:
        return None


class Compiler:
    def __init__(self, framework, package):
        self.framework, self.package = framework, package
        self.ids = {}  # (type, name) -> resource id of this app's own resources

    def reference(self, text):
        """'@[package:]type/name' as a resource id."""
        body = text[1:]
        if body == 'null':
            return 0
        if body.startswith('+') or body.startswith('*'):
            raise Unsupported('Reference %s: created and private references are not supported' % text)
        package, _, rest = body.rpartition(':')
        kind, slash, name = rest.partition('/')
        if not slash:
            raise Unsupported('Malformed reference %s' % text)
        if package == 'android':
            return self.framework.identifier(kind, name)
        if package not in ('', self.package):
            raise Unsupported('Reference %s: unknown package' % text)
        if (kind, name) not in self.ids:
            raise Unsupported('Reference %s: no such resource in the app' % text)
        return self.ids[(kind, name)]

    def value(self, attribute, text, where):
        """Compile one attribute value by the attribute's format, in aapt2's order. Returns (type, data or text)."""
        formats = FORMATS.get(attribute)
        if formats is None:
            raise Unsupported('%s: the format of android:%s is not listed in FORMATS in tooling/ui_host/build_resources.py. '
                              'Add it from the platform attrs.xml.' % (where, attribute))
        formats = set(formats.split('|'))
        if text.startswith('@'):
            return TYPE_REFERENCE, self.reference(text)
        if text.startswith('?'):
            raise Unsupported('%s: theme attribute references are not supported' % where)
        if 'color' in formats and text.startswith('#'):
            color = parse_color(text)
            if color:
                return color
        if 'boolean' in formats and text.lower() in ('true', 'false'):
            return TYPE_INT_BOOLEAN, 0xffffffff if text.lower() == 'true' else 0
        if 'integer' in formats:
            try:
                if text.lower().startswith('0x'):
                    return TYPE_INT_HEX, int(text, 16) & 0xffffffff
                return TYPE_INT_DEC, int(text, 10) & 0xffffffff
            except ValueError:
                pass
        if formats & {'float', 'dimension'}:
            number = parse_number(text)
            if number and number[1] is None and 'float' in formats:
                return TYPE_FLOAT, struct.unpack('<I', struct.pack('<f', number[0]))[0]
            if number and number[1] is not None and 'dimension' in formats:
                return TYPE_DIMENSION, complex_value(number[0], number[1])
        if 'flags' in formats:
            total = 0
            for part in text.split('|'):
                if part.strip() not in FLAGS[attribute]:
                    raise Unsupported('%s: unknown android:%s value %r' % (where, attribute, part))
                total |= FLAGS[attribute][part.strip()]
            return TYPE_INT_HEX, total
        if 'string' in formats:
            return TYPE_STRING, text
        raise Unsupported('%s: %r is not a valid android:%s (%s)' % (where, text, attribute, '|'.join(sorted(formats))))

    # Binary XML -----------------------------------------------------------------------------

    def xml(self, path, utf8, manifest=False):
        """Flatten one XML file to the binary form (ResXMLTree)."""
        events, namespaces = [], []
        parser = expat.ParserCreate(namespace_separator='\n')
        parser.ordered_attributes = True
        parser.buffer_text = True

        def split(name):
            uri, separator, local = name.rpartition('\n')
            return (uri if separator else None), local

        def start(name, attributes):
            for prefix, uri in namespaces:
                events.append(('namespace', prefix, uri, parser.CurrentLineNumber))
            del namespaces[:]
            uri, local = split(name)
            pairs = [split(attributes[i]) + (attributes[i + 1],) for i in range(0, len(attributes), 2)]
            events.append(('start', uri, local, pairs, parser.CurrentLineNumber))

        parser.StartNamespaceDeclHandler = lambda prefix, uri: namespaces.append((prefix, uri))
        parser.EndNamespaceDeclHandler = lambda prefix: events.append(('end-namespace', prefix, parser.CurrentLineNumber))
        parser.StartElementHandler = start
        parser.EndElementHandler = lambda name: events.append(('end',) + split(name) + (parser.CurrentLineNumber,))

        def text(data):
            if data.strip():
                raise Unsupported('%s: text content is not supported in this file' % path)
        parser.CharacterDataHandler = text
        parser.Parse(Path(path).read_bytes(), True)

        pool, late = StringPool(utf8), []  # strings without a resource id are numbered after the attribute names
        resource_names = {}

        def later(text_value):
            holder = [text_value, None]
            late.append(holder)
            return holder

        body, declared, element_stack = [], {}, []
        for event in events:
            if event[0] == 'namespace':
                _, prefix, uri, line = event
                declared[prefix] = uri
                body.append(('namespace', 0x0100, line, later(prefix or ''), later(uri)))
            elif event[0] == 'end-namespace':
                _, prefix, line = event
                body.append(('namespace', 0x0101, line, later(prefix or ''), later(declared[prefix])))
            elif event[0] == 'end':
                _, uri, local, line = event
                element_stack.pop()
                body.append(('end', line, later(uri) if uri else None, later(local)))
            else:
                _, uri, local, pairs, line = event
                element_stack.append(local)
                compiled = []
                for attr_uri, attr_name, raw in pairs:
                    where = '%s:%d' % (Path(path).name, line)
                    if attr_uri == ANDROID_NS:
                        identifier = self.framework.identifier('attr', attr_name)
                        if manifest and attr_name == 'name' and local in CLASS_ELEMENTS:
                            raw = self.package + raw if raw.startswith('.') else raw if '.' in raw else self.package + '.' + raw
                        kind, data = self.value(attr_name, raw, where)
                        resource_names[identifier] = attr_name
                    elif attr_uri is None:
                        identifier, kind, data = None, TYPE_STRING, raw
                    else:
                        raise Unsupported('%s: attributes in namespace %s are not supported' % (where, attr_uri))
                    compiled.append((identifier, attr_uri, attr_name, kind, data))
                compiled.sort(key=lambda a: (0, a[0], '') if a[0] is not None else (1, 0, a[2]))
                attributes = []
                for identifier, attr_uri, attr_name, kind, data in compiled:
                    name_ref = ('id', identifier) if identifier is not None else later(attr_name)
                    value_ref = later(data) if kind == TYPE_STRING else None
                    attributes.append((later(attr_uri) if attr_uri else None, name_ref, kind, data, value_ref))
                body.append(('start', line, later(uri) if uri else None, later(local), attributes))

        ordered = sorted(resource_names)
        for identifier in ordered:
            pool.add(resource_names[identifier], identifier)
        for holder in late:
            holder[1] = pool.add(holder[0])

        def ref(holder):
            if holder is None:
                return NO_INDEX
            if isinstance(holder, tuple):
                return pool.keys[(resource_names[holder[1]], holder[1])]
            return holder[1]

        out = bytearray()
        for item in body:
            if item[0] == 'namespace':
                _, kind, line, prefix, uri = item
                out += struct.pack('<HHIIIII', kind, 16, 24, line, NO_INDEX, ref(prefix), ref(uri))
            elif item[0] == 'end':
                _, line, uri, name = item
                out += struct.pack('<HHIIIII', 0x0103, 16, 24, line, NO_INDEX, ref(uri), ref(name))
            else:
                _, line, uri, name, attributes = item
                out += struct.pack('<HHIIIIIHHHHHH', 0x0102, 16, 36 + 20 * len(attributes), line, NO_INDEX,
                                   ref(uri), ref(name), 20, 20, len(attributes), 0, 0, 0)
                for attr_uri, name_ref, kind, data, value_ref in attributes:
                    typed = ref(value_ref) if kind == TYPE_STRING else data
                    out += struct.pack('<IIIHBBI', ref(attr_uri), ref(name_ref), ref(value_ref) if kind == TYPE_STRING else NO_INDEX,
                                       8, 0, kind, typed)
        strings = pool.chunk()
        resource_map = struct.pack('<HHI', 0x0180, 8, 8 + 4 * len(ordered)) + b''.join(struct.pack('<I', i) for i in ordered)
        return struct.pack('<HHI', 0x0003, 8, 8 + len(strings) + len(resource_map) + len(out)) + strings + resource_map + bytes(out)

    # Resource table ---------------------------------------------------------------------------

    def styles(self, path):
        """The <style> resources of one values file: {name: (parent text or None, [(attribute, text, line)])}."""
        found, state = {}, {'style': None, 'item': None, 'text': ''}
        parser = expat.ParserCreate()
        parser.buffer_text = True

        def start(name, attributes):
            where = '%s:%d' % (Path(path).name, parser.CurrentLineNumber)
            if name == 'resources' and state['style'] is None:
                return
            if name == 'style' and state['style'] is None:
                state['style'] = attributes['name']
                found[attributes['name']] = (attributes.get('parent'), [])
            elif name == 'item' and state['style'] is not None and state['item'] is None:
                state['item'], state['text'] = (attributes['name'], parser.CurrentLineNumber), ''
            else:
                raise Unsupported('%s: <%s> resources are not supported; only <style> is' % (where, name))

        def end(name):
            if name == 'item':
                found[state['style']][1].append((state['item'][0], state['text'].strip(), state['item'][1]))
                state['item'] = None
            elif name == 'style':
                state['style'] = None

        def text(data):
            if state['item'] is not None:
                state['text'] += data
            elif data.strip():
                raise Unsupported('%s: unexpected text' % path)
        parser.StartElementHandler, parser.EndElementHandler, parser.CharacterDataHandler = start, end, text
        parser.Parse(Path(path).read_bytes(), True)
        return found

    def table(self, res):
        """Compile the res folder. Returns (resources.arsc bytes, {archive path: file bytes})."""
        files, styles = {}, {}
        for folder in sorted(p for p in Path(res).iterdir() if p.is_dir()):
            if '-' in folder.name:
                raise Unsupported('res/%s: qualified resource folders are not supported' % folder.name)
            for path in sorted(folder.iterdir()):
                if folder.name == 'values':
                    for name, style in self.styles(path).items():
                        if name in styles:
                            raise Unsupported('Duplicate style %s' % name)
                        styles[name] = (style, path.name)
                elif path.suffix == '.xml':
                    files[(folder.name, path.stem)] = path
                else:
                    raise Unsupported('res/%s/%s: only XML file resources are supported' % (folder.name, path.name))
        entries = {}  # type -> sorted names
        for kind, name in files:
            entries.setdefault(kind, []).append(name)
        if styles:
            entries['style'] = list(styles)
        types = sorted(entries)
        for type_index, kind in enumerate(types):
            entries[kind].sort()
            for entry_index, name in enumerate(entries[kind]):
                self.ids[(kind, name)] = (APP_PACKAGE_ID << 24) | ((type_index + 1) << 16) | entry_index

        values, keys, type_names = StringPool(True), StringPool(True), StringPool(False)
        compiled_files, type_chunks = {}, bytearray()
        for type_index, kind in enumerate(types):
            type_names.add(kind)
            bodies = []
            for name in entries[kind]:
                key = keys.add(name)
                if kind == 'style':
                    (parent, items), source = styles[name]
                    parent_id = 0
                    if parent:
                        parent_id = self.reference('@' + parent if '/' in parent else '@style/' + parent)
                    maps = []
                    for item, text, line in items:
                        where = '%s:%d' % (source, line)
                        if not item.startswith('android:'):
                            raise Unsupported('%s: style item %s: only android: attributes are supported' % (where, item))
                        attribute = item[len('android:'):]
                        value_type, data = self.value(attribute, text, where)
                        if value_type == TYPE_STRING:
                            data = values.add(data)
                        maps.append((self.framework.identifier('attr', attribute), value_type, data))
                    maps.sort()
                    body = struct.pack('<HHIII', 16, 0x0001, key, parent_id, len(maps))
                    body += b''.join(struct.pack('<IHBBI', attr, 8, 0, value_type, data) for attr, value_type, data in maps)
                else:
                    target = 'res/%s/%s.xml' % (kind, name)
                    compiled_files[target] = files[(kind, name)]
                    body = struct.pack('<HHI', 8, 0, key) + struct.pack('<HBBI', 8, 0, TYPE_STRING, values.add(target))
                bodies.append(body)
            count = len(bodies)
            type_chunks += struct.pack('<HHIBBHI', 0x0202, 16, 16 + 4 * count, type_index + 1, 0, 1, count) + b'\0' * (4 * count)
            offsets, data = [], bytearray()
            for body in bodies:
                offsets.append(len(data))
                data += body
            header = 20 + 64
            start = header + 4 * count
            type_chunks += (struct.pack('<HHIBBHII', 0x0201, header, start + len(data), type_index + 1, 0, 0, count, start)
                            + struct.pack('<I', 64) + b'\0' * 60
                            + b''.join(struct.pack('<I', o) for o in offsets) + bytes(data))
        type_pool, key_pool, value_pool = type_names.chunk(), keys.chunk(), values.chunk()
        name = self.package.encode('utf-16-le')
        if len(name) > 254:
            raise Unsupported('Package name too long')
        package_header = 288
        package = (struct.pack('<HHII', 0x0200, package_header, package_header + len(type_pool) + len(key_pool) + len(type_chunks), APP_PACKAGE_ID)
                   + name + b'\0' * (256 - len(name))
                   + struct.pack('<IIIII', package_header, len(type_names.texts), package_header + len(type_pool), len(keys.texts), 0)
                   + type_pool + key_pool + bytes(type_chunks))
        table = struct.pack('<HHII', 0x0002, 12, 12 + len(value_pool) + len(package), 1) + value_pool + package
        return table, {target: self.xml(path, utf8=True) for target, path in compiled_files.items()}


def write_archive(output, entries):
    """A deterministic archive of uncompressed entries, each aligned to four bytes as zipalign leaves an APK."""
    output.parent.mkdir(parents=True, exist_ok=True)
    pending = output.with_name(output.name + '.pending')
    with zipfile.ZipFile(pending, 'w', zipfile.ZIP_STORED) as archive:
        for name in sorted(entries):
            info = zipfile.ZipInfo(name, (2008, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_STORED
            info.external_attr = 0o644 << 16
            position = archive.fp.tell() + 30 + len(name.encode('utf-8'))
            padding = -position % 4
            if padding:
                # A well formed extra field (the alignment record zipalign writes) that ends the header on a boundary.
                size = padding + 4 if padding >= 2 else padding + 8
                info.extra = struct.pack('<HHH', 0xd935, size - 4, 4) + b'\0' * (size - 6)
            archive.writestr(info, entries[name])
    pending.replace(output)


def build(root, framework_jar, output, extra_assets=()):
    app = root / 'android/app/src/main'
    manifest = app / 'AndroidManifest.xml'
    package = None

    def first(name, attributes):
        nonlocal package
        if package is None:
            package = attributes.get('package')
    probe = expat.ParserCreate()
    probe.StartElementHandler = first
    probe.Parse(manifest.read_bytes(), True)
    if not package:
        raise Unsupported('AndroidManifest.xml has no package attribute')
    compiler = Compiler(Framework(framework_jar), package)
    table, files = compiler.table(app / 'res')
    entries = dict(files)
    entries['resources.arsc'] = table
    entries['AndroidManifest.xml'] = compiler.xml(manifest, utf8=False, manifest=True)
    assets = app / 'assets'
    if not (assets / 'crossword-engine.js').is_file():
        raise Unsupported('The app assets are missing. Run node engine/build.mjs and python3 tooling/prepare_assets.py first.')
    for path in sorted(p for p in assets.rglob('*') if p.is_file()):
        entries['assets/' + path.relative_to(assets).as_posix()] = path.read_bytes()
    for target, path in extra_assets:
        entries['assets/' + target] = Path(path).read_bytes()
    write_archive(output, entries)
    return {'package': package, 'resources': {'%s/%s' % key: '0x%08x' % value for key, value in sorted(compiler.ids.items())},
            'entries': len(entries), 'bytes': output.stat().st_size}


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('--framework', required=True, help='Robolectric android-all jar (for android.R identifiers)')
    parser.add_argument('--output', required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[2]
    # tooling/build_apk.py adds the runtime licenses to the APK's assets at packaging time; mirror it.
    extra = [('licenses/runtime/' + p.name, p) for p in sorted((root / 'tooling/licenses').glob('*.txt'))]
    try:
        result = build(root, Path(args.framework), Path(args.output), extra)
    except Unsupported as error:
        print('build_resources: ' + str(error), file=sys.stderr)
        return 1
    print('Resource archive: %(entries)d entries, %(bytes)d bytes, package %(package)s' % result)
    return 0


if __name__ == '__main__':
    sys.exit(main())
