"""Inspect the physical files downloaded by verify-phase6-finalization.mjs.

Requires pypdf in the verification environment; does not modify application data.
"""
import hashlib
import json
from pathlib import Path
import xml.etree.ElementTree as ET
from zipfile import ZipFile

from pypdf import PdfReader

root = Path(__file__).resolve().parents[1]
directory = root / '.local-acceptance' / 'phase6-finalization'
results = json.loads((directory / 'results.json').read_text(encoding='utf-8'))
assert {item['kind'] for item in results} == {'SOFTWARE', 'QUANTITATIVE'}
verified = []
for item in results:
    assert item['finalStatus'] == 'FINAL' and not item['validation']['errors']
    pdf = directory / f"{item['projectId']}.pdf"
    docx = directory / f"{item['projectId']}.docx"
    assert pdf.read_bytes().startswith(b'%PDF-')
    reader = PdfReader(pdf)
    assert len(reader.pages) > 0
    pdf_text = '\n'.join(page.extract_text() or '' for page in reader.pages)
    with ZipFile(docx) as archive:
        assert archive.testzip() is None
        document = ET.fromstring(archive.read('word/document.xml'))
        docx_text = ' '.join(document.itertext())
    for text in (pdf_text, docx_text):
        text = ' '.join(text.split())
        assert 'Statistical Methods' in text, 'Cited source title missing'
        assert 'Iowa State University Press' in text, 'Manual citation omitted from bibliography'
        assert 'mean' in text.lower() and '2.5' in text, 'Observed numerical content missing'
    verified.append({
        'kind': item['kind'], 'projectId': item['projectId'], 'reportId': item['reportId'],
        'pdfPages': len(reader.pages), 'pdfTextCharacters': len(pdf_text),
        'pdfBytes': pdf.stat().st_size, 'pdfSha256': hashlib.sha256(pdf.read_bytes()).hexdigest(),
        'docxBytes': docx.stat().st_size, 'docxSha256': hashlib.sha256(docx.read_bytes()).hexdigest(),
        'manualBibliographyAndNumericContentPresent': True,
    })
(directory / 'artifact-verification.json').write_text(json.dumps(verified, indent=2) + '\n', encoding='utf-8')
print(json.dumps(verified, indent=2))
print('PHYSICAL PDF AND DOCX CONTENT VERIFICATION PASSED')
