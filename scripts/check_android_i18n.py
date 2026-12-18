"""Check Android default/English resource parity and the bundled name index."""
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'androidApp/src/main/res'
FORMAT = re.compile(r'%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([tT]?[a-zA-Z])')


def signature(node):
    if node.get('formatted') == 'false':
        return []
    text = ''.join(node.itertext()).replace('%%', '').replace('%n', '')
    return sorted((int(index or position), kind) for position, (index, kind)
                  in enumerate(FORMAT.findall(text), 1))


def resources(folder):
    result = {}
    for path in sorted((RES / folder).glob('*.xml')):
        for node in ET.parse(path).getroot():
            if node.tag not in ('string', 'plurals', 'string-array') or node.get('translatable') == 'false':
                continue
            key = node.attrib['name']
            if key in result:
                raise ValueError(f'{path}: duplicate {key}')
            if node.tag == 'plurals':
                variants = {item.attrib['quantity']: signature(item) for item in node}
                required = {'one', 'other'} if folder == 'values-en' else {'other'}
                if not required.issubset(variants) or any(v != variants['other'] for v in variants.values()):
                    raise ValueError(f'{path}: inconsistent quantities for {key}: {variants}')
                args = variants['other']
            elif node.tag == 'string-array':
                args = [signature(item) for item in node]
            else:
                args = signature(node)
            result[key] = node.tag, args
    return result


def main():
    zh, en = resources('values'), resources('values-en')
    issues = [f'{k}: {zh.get(k)} vs {en.get(k)}' for k in sorted(zh.keys() | en.keys()) if zh.get(k) != en.get(k)]
    data = ROOT / 'downloadPage/src/i18n/data'
    terms = json.loads((data / 'glossary.json').read_text(encoding='utf-8'))
    names, queries = {}, {}
    for term in terms:
        name = term['zh']
        for alias in (name, term.get('rankingName', name), *term.get('aliases', [])):
            if names.setdefault(alias, name) != name:
                issues.append(f'Conflicting source alias: {alias}')
        query = re.sub(r'[\s_-]', '', term['en'].lower())
        if not query or queries.setdefault(query, name) != name:
            issues.append(f'Conflicting or empty English name: {term}')
    if issues:
        raise SystemExit('\n'.join(issues))
    print(f'OK: {len(zh)} bilingual resources, {len(terms)} glossary entries')


if __name__ == '__main__':
    main()
