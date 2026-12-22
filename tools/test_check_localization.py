"""Fixtures for tools/check_localization.py. Invalid input must yield a non-zero result."""
from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_localization as checker  # noqa: E402


def write_xml(folder: Path, body: str, name: str = "strings.xml") -> None:
    folder.mkdir(parents=True, exist_ok=True)
    (folder / name).write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n' + body + "\n</resources>\n",
        encoding="utf-8",
    )


class CheckLocalizationTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.fa = self.root / "values"
        self.en = self.root / "values-en"

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def run_pair(self) -> list[str]:
        errors: list[str] = []
        checker.check_pair(self.fa, self.en, errors)
        return errors

    def test_valid_pair_passes(self) -> None:
        write_xml(self.fa, '<string name="hello">سلام %1$s</string>')
        write_xml(self.en, '<string name="hello">Hello %1$s</string>')
        self.assertEqual(self.run_pair(), [])

    def test_empty_english_fails(self) -> None:
        write_xml(self.fa, '<string name="hello">سلام</string>')
        write_xml(self.en, '<string name="hello"></string>')
        errors = self.run_pair()
        self.assertTrue(any("empty" in e for e in errors), errors)

    def test_whitespace_english_fails(self) -> None:
        write_xml(self.fa, '<string name="hello">سلام</string>')
        write_xml(self.en, '<string name="hello">   </string>')
        errors = self.run_pair()
        self.assertTrue(any("empty" in e for e in errors), errors)

    def test_missing_and_extra_keys(self) -> None:
        write_xml(self.fa, '<string name="a">آ</string><string name="b">ب</string>')
        write_xml(self.en, '<string name="a">A</string><string name="c">C</string>')
        errors = self.run_pair()
        self.assertTrue(any("missing English" in e for e in errors), errors)
        self.assertTrue(any("extra English" in e for e in errors), errors)

    def test_duplicate_key_fails(self) -> None:
        write_xml(self.fa, '<string name="hello">سلام</string>', "one.xml")
        write_xml(self.fa, '<string name="hello">درود</string>', "two.xml")
        write_xml(self.en, '<string name="hello">Hello</string>')
        errors = self.run_pair()
        self.assertTrue(any("duplicate key" in e for e in errors), errors)

    def test_placeholder_mismatch(self) -> None:
        write_xml(self.fa, '<string name="hello">سلام %1$s %2$d</string>')
        write_xml(self.en, '<string name="hello">Hello %1$s</string>')
        errors = self.run_pair()
        self.assertTrue(any("placeholders differ" in e for e in errors), errors)

    def test_type_mismatch(self) -> None:
        write_xml(self.fa, '<string name="hello">سلام</string>')
        write_xml(
            self.en,
            '<string-array name="hello"><item>Hello</item></string-array>',
        )
        errors = self.run_pair()
        self.assertTrue(any("type mismatch" in e for e in errors), errors)

    def test_array_count_mismatch(self) -> None:
        write_xml(self.fa, '<string-array name="days"><item>یک</item><item>دو</item></string-array>')
        write_xml(self.en, '<string-array name="days"><item>One</item></string-array>')
        errors = self.run_pair()
        self.assertTrue(any("array count differs" in e for e in errors), errors)

    def test_plurals_need_english_categories(self) -> None:
        write_xml(
            self.fa,
            '<plurals name="n"><item quantity="other">%d ایستگاه</item></plurals>',
        )
        write_xml(
            self.en,
            '<plurals name="n"><item quantity="other">%d stations</item></plurals>',
        )
        errors = self.run_pair()
        self.assertTrue(any("English plural missing" in e for e in errors), errors)

    def test_escaped_percent_is_allowed(self) -> None:
        write_xml(self.fa, '<string name="p">۹۹٪</string>')
        write_xml(self.en, '<string name="p">99%%</string>')
        self.assertEqual(self.run_pair(), [])

    def test_unescaped_percent_fails(self) -> None:
        write_xml(self.fa, '<string name="p">100%</string>')
        write_xml(self.en, '<string name="p">100%</string>')
        errors = self.run_pair()
        self.assertTrue(any("unescaped percent" in e for e in errors), errors)

    def test_persian_leftover_fails(self) -> None:
        write_xml(self.fa, '<string name="hello">سلام</string>')
        write_xml(self.en, '<string name="hello">سلام</string>')
        errors = self.run_pair()
        self.assertTrue(any("Persian leftover" in e for e in errors), errors)

    def test_bilingual_language_page_keeps_persian(self) -> None:
        write_xml(self.fa, '<string name="language_title">زبان</string>')
        write_xml(self.en, '<string name="language_title">زبان</string>')
        self.assertEqual(self.run_pair(), [])

    def test_translatable_false_must_not_appear_in_english(self) -> None:
        write_xml(self.fa, '<string name="app_id" translatable="false">ir.metromax</string>')
        write_xml(self.en, '<string name="app_id">ir.metromax</string>')
        errors = self.run_pair()
        self.assertTrue(any("non-translatable" in e for e in errors), errors)

    def test_broken_ref_fails(self) -> None:
        write_xml(self.fa, '<string name="hello">@string/missing</string>')
        write_xml(self.en, '<string name="hello">@string/missing</string>')
        errors = self.run_pair()
        self.assertTrue(any("broken ref" in e for e in errors), errors)

    def test_invalid_xml_fails(self) -> None:
        self.fa.mkdir()
        (self.fa / "strings.xml").write_text("<resources><string name='a'>", encoding="utf-8")
        write_xml(self.en, '<string name="a">A</string>')
        errors = self.run_pair()
        self.assertTrue(any("invalid XML" in e for e in errors), errors)

    def test_main_nonzero_on_errors(self) -> None:
        self.assertEqual(checker.main(), 0 if not checker.check() else 1)


if __name__ == "__main__":
    unittest.main()
