import unittest
from update_syllabus import listing_links, document_semesters, pdf_courses, scheme_facts, search_index


class SyllabusUpdaterTest(unittest.TestCase):
    def test_official_listing_only(self):
        html = """<table><tr><th>First Year</th><th>Second Year</th></tr>
          <tr><td><a data-syl-title="2026" href="https://msrit.edu/storage/syllabus/eie/foo.pdf">PDF</a></td>
          <td><a data-syl-title="2025" href="https://example.org/storage/syllabus/eie/bad.pdf">PDF</a></td></tr></table>"""
        self.assertEqual([(1, '2026', 'eie/foo.pdf')], listing_links(html, 'https://msrit.edu/departments/eie'))

    def test_document_semesters(self):
        self.assertEqual([5, 6], document_semesters('V & VI SEMESTER'))
        self.assertEqual([], document_semesters('Syllabus 2026'))

    def test_explicit_elective_table_caption(self):
        facts, _ = scheme_facts(['SI. Course Code  Course Name  Credits\n1. CSE551  Secure Programming  2  0  1  3\nV Semester-List of Courses for Program Elective Course-1'])
        self.assertIn('ELECTIVES', {group for group, _ in facts['CSE551']})

    def test_no_category_guess_from_title(self):
        pages = ['Data Science Lab\nCourse Code: CS51  Credits: 3']
        courses, _ = pdf_courses(pages)
        self.assertEqual('UNCLASSIFIED', courses[0].group)
        self.assertEqual(1, courses[0].page)

    def test_search_index_bounds(self):
        self.assertEqual('alpha 1,2\nbeta 1\n', search_index(['alpha beta alpha', 'alpha']))


if __name__ == '__main__':
    unittest.main()
