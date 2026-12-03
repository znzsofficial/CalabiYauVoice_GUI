"""Report the live CI result. A cached/skipped run is not proof of current Wiki compatibility."""
import json
import os
from collections import Counter
from pathlib import Path
from xml.etree import ElementTree as ET


WIKI_TEST_PACKAGE = 'com.nekolaska.calabiyau.feature.wiki.'
LIVE_TEST_CLASS = WIKI_TEST_PACKAGE + 'LiveWikiSnapshotTest'
LIVE_PROBES = frozenset({
    'fetchesAndParsesCurrentWikiHtmlWhenEnabled',
    'fetchesAndParsesPcItemCatalogWhenEnabled',
    'fetchesAndParsesMobileItemCatalogWhenEnabled',
    'fetchesAndParsesWeaponSkinModuleWhenEnabled',
    'fetchesAndParsesListedActivityDetailWhenEnabled',
    'fetchesAndParsesExtractionArmorWhenEnabled',
    'fetchesAndParsesAnnouncementsAndWeaponsWhenEnabled',
    'fetchesAndParsesCostumeFilterWhenEnabled',
    'fetchesAndParsesMapListWhenEnabled',
})
SAMPLES = {
    'activity-detail.json': ('text', 'wikitext'),
    'extraction-armor.json': ('text',),
}


def report(build, gradle_ok):
    try:
        tests = [case for path in (build / 'test-results/testDebugUnitTest').glob('TEST-*.xml')
                 for case in ET.parse(path).getroot().iter('testcase')]
    except (OSError, ET.ParseError) as exc:
        return False, False, f'无法读取本次 JUnit 报告：{exc}'
    failures = [(case.get('name'), exc) for case in tests for exc in case if exc.tag in ('failure', 'error')]
    if failures:
        limited_only = all(exc.get('type') == WIKI_TEST_PACKAGE + 'WikiAccessLimited' for _, exc in failures)
        label = 'Wiki 拒绝或限制访问，未完成兼容性检查' if limited_only else '测试失败，请检查页面、网络或解析器'
        details = [f"- `{name}`: {exc.get('message').splitlines()[0][:400]}" for name, exc in failures if exc.get('message')]
        return False, not limited_only, '\n'.join([label, *details])
    if not gradle_ok:
        return False, False, 'Gradle 未成功完成；请检查构建日志。没有证据表明 Wiki 页面不兼容。'

    live = [case for case in tests if case.get('classname') == LIVE_TEST_CLASS
            and case.get('name', '').endswith('WhenEnabled')]
    counts = Counter(case.get('name') for case in live)
    missing = LIVE_PROBES - counts.keys()
    unexpected = counts.keys() - LIVE_PROBES
    duplicates = {name for name, count in counts.items() if count > 1}
    skipped = {case.get('name') for case in live if case.find('skipped') is not None}
    if missing or unexpected or duplicates or skipped:
        details = ['联网用例报告不完整；本次不能算作通过。']
        for label, names in [('缺失', missing), ('未登记', unexpected), ('重复', duplicates), ('跳过', skipped)]:
            if names:
                details.append(f'- {label}：' + ', '.join(f'`{name}`' for name in sorted(names)))
        return False, False, '\n'.join(details)

    lines = [f'本次执行了 {len(LIVE_PROBES)} 项联网测试。']
    for name, fields in SAMPLES.items():
        path = build / 'live-wiki' / name
        try:
            body = path.read_bytes()
            parsed = json.loads(body)['parse']
            title = parsed['title']
            content = [parsed[field]['*'] for field in fields]
        except FileNotFoundError:
            return False, False, f'未找到本次实抓响应 `{name}`；请检查测试任务是否误用了缓存。'
        except (OSError, ValueError, KeyError, TypeError):
            return False, False, f'本次实抓响应 `{name}` 无法读取或不是完整的 Wiki parse 响应。'
        if not all(isinstance(value, str) and value.strip() for value in [title, *content]):
            return False, False, f'本次实抓响应 `{name}` 缺少页名或正文。'
        lines.append(f'- {title}（{len(body):,} 字节）')
    return True, False, '\n'.join(lines)


if __name__ == '__main__':
    ok, issue, message = report(Path('androidApp/build'), os.environ['SMOKE_OUTCOME'] == 'success')
    with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as summary:
        print('### Wiki 实时检查', message, sep='\n\n', file=summary)
    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as output:
        print('issue=' + str(issue).lower(), file=output)
    print(message)
    raise SystemExit(0 if ok else 1)
