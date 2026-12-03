"""Run offline: python -B -m unittest discover -s scripts -p test_report_wiki_smoke.py"""
import json
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from xml.etree import ElementTree as ET

from report_wiki_smoke import LIVE_PROBES, LIVE_TEST_CLASS, WIKI_TEST_PACKAGE, report


class WikiSmokeReportTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.build = Path(directory.name)
        self.results = self.build / 'test-results/testDebugUnitTest'
        self.results.mkdir(parents=True)
        self.samples = self.build / 'live-wiki'
        self.samples.mkdir()
        self.write_sample('activity-detail.json', '限时活动', wikitext={'*': '活动奖励'})
        self.write_sample('extraction-armor.json', '弦溯防具')

    def write_sample(self, name, title, **fields):
        page = {'parse': {'title': title, 'text': {'*': '<p>详细数据</p>'}, **fields}}
        (self.samples / name).write_text(json.dumps(page, ensure_ascii=False), encoding='utf-8')

    def cases(self):
        self.suite = ET.Element('testsuite')
        return {name: ET.SubElement(self.suite, 'testcase', name=name, classname=LIVE_TEST_CLASS)
                for name in sorted(LIVE_PROBES)}

    def result(self, gradle_ok=True):
        ET.ElementTree(self.suite).write(self.results / 'TEST-live.xml')
        return report(self.build, gradle_ok)

    def test_success_requires_both_response_samples(self):
        self.cases()
        ok, issue, message = self.result()
        self.assertTrue(ok)
        self.assertFalse(issue)
        self.assertIn('9 项联网测试', message)
        self.assertIn('限时活动', message)
        self.assertIn('弦溯防具', message)

        (self.samples / 'activity-detail.json').unlink()
        self.assertEqual((False, False), self.result()[:2])
        self.write_sample('activity-detail.json', '限时活动', wikitext={'*': '活动奖励'})
        self.write_sample('extraction-armor.json', '弦溯防具', text={'*': ''})
        self.assertEqual((False, False), self.result()[:2])

    def test_each_of_the_nine_probes_must_be_present_and_not_skipped(self):
        self.assertEqual(9, len(LIVE_PROBES))
        for name in sorted(LIVE_PROBES):
            with self.subTest(probe=name):
                cases = self.cases()
                self.suite.remove(cases[name])
                ET.SubElement(self.suite, 'testcase', name=name, classname='UnrelatedTest')
                ok, issue, message = self.result()
                self.assertEqual((False, False), (ok, issue))
                self.assertIn(name, message)

                cases = self.cases()
                ET.SubElement(cases[name], 'skipped')
                ok, issue, message = self.result()
                self.assertEqual((False, False), (ok, issue))
                self.assertIn(name, message)

    def test_duplicate_probe_or_skipped_gradle_step_cannot_pass(self):
        cases = self.cases()
        ET.SubElement(self.suite, 'testcase', **next(iter(cases.values())).attrib)
        self.assertEqual((False, False), self.result()[:2])
        self.cases()
        self.assertEqual((False, False), self.result(gradle_ok=False)[:2])

    def test_upstream_access_limit_fails_without_a_parser_issue(self):
        first, second, *_ = self.cases().values()
        ET.SubElement(first, 'failure', type=WIKI_TEST_PACKAGE + 'WikiAccessLimited', message='HTTP 429')
        self.assertEqual((False, False), self.result(gradle_ok=False)[:2])
        ET.SubElement(second, 'failure', type='java.lang.AssertionError', message='missing article body')
        self.assertEqual((False, True), self.result(gradle_ok=False)[:2])
