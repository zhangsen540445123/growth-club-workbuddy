import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location('align_env', Path(__file__).with_name('align_env.py'))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class AlignmentTests(unittest.TestCase):
    def test_exact_lines_preserve_empty_quotes_references_and_equals(self):
        template = '# heading\nA=default\n\nB=new\nC=new\nD=new\n'
        current = 'D="a=b#c"\nC=${A}/api\nA=\nB=\'quoted value\'\n'
        result, added = module.render(template, current)
        self.assertEqual(result, '# heading\nA=\n\nB=\'quoted value\'\nC=${A}/api\nD="a=b#c"\n')
        self.assertEqual(added, [])
        self.assertEqual(module.render(template, result)[0], result)

    def test_new_variables_use_template_defaults(self):
        result, added = module.render('A=one\nB=two\n', 'A=existing\n')
        self.assertEqual(result, 'A=existing\nB=two\n')
        self.assertEqual(added, ['B'])

    def test_unknown_duplicate_and_multiline_are_rejected(self):
        for template, current in [('A=1\n', 'B=2\n'), ('A=1\nA=2\n', ''), ('A=1\n', 'A=2\nA=3\n'), ('A=1\n', 'A="first\nsecond"\n')]:
            with self.assertRaises(module.AlignmentError):
                module.render(template, current)

    def test_repository_template_is_valid(self):
        template = Path(__file__).resolve().parents[1].joinpath('.env.example').read_text(encoding='utf-8-sig')
        result, added = module.render(template, template)
        self.assertEqual(added, [])
        self.assertEqual(module.assignments(template), module.assignments(result))


if __name__ == '__main__':
    unittest.main()
