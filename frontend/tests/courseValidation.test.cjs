const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const ts = require('typescript');
const source = fs.readFileSync(require('node:path').join(__dirname, '../pages/moderator/CourseFormModal.tsx'), 'utf8');
const compiled = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.ReactJSX } });
const helpers = {};
new Function('exports', 'require', compiled.outputText)(helpers, () => ({}));
const valid = { code: 'JPD113', name: 'Nhật 1', description: '', thumbnailUrl: '', displayOrder: '0', status: 'DRAFT', jlptLevel: null };
const validate = patch => helpers.validateCourse({ ...valid, ...patch });

test('accepts letters, digits and Vietnamese accents including decomposed text', () => {
  for (const name of ['Nhật 1', 'Tiếng Nhật N5', 'Nhật 1'.normalize('NFD')]) assert.deepEqual(validate({ name }), {});
  assert.deepEqual(validate({ code: ' JPD113 ', name: ' Nhật 1 ' }), {});
  assert.deepEqual(validate({ code: 'Nhật1' }), {});
});
test('rejects special characters in both code and name', () => {
  for (const character of ['@', '#', '$', '%', '_', '-', '.', '/', '!', '🙂', '\t', '\n', '\u200b', '\u0301']) {
    assert.ok(validate({ code: character + 'N5' }).code, character);
    assert.ok(validate({ name: character + 'Nhật 1' }).name, character);
  }
  assert.ok(validate({ code: 'JPD 113' }).code);
  assert.ok(validate({ code: 'JPD113\n' }).code);
  assert.ok(validate({ name: 'Nhật 1\n' }).name);
});
test('accepts optional empty fields and boundary values', () => {
  assert.deepEqual(validate({}), {});
  assert.deepEqual(validate({ code: 'A'.repeat(20), name: 'N'.repeat(150), displayOrder: '2147483647', thumbnailUrl: 'https://example.com/a.png', jlptLevel: 'N5' }), {});
});
test('rejects empty and whitespace required text and excessive lengths', () => {
  assert.ok(validate({ code: '  ', name: '' }).code);
  assert.ok(validate({ code: '  ', name: '' }).name);
  for (const [field, length] of [['code', 21], ['name', 151], ['description', 10001], ['thumbnailUrl', 501]]) assert.ok(validate({ [field]: 'a'.repeat(length) })[field]);
});
test('does not turn blank order into zero or accept fractional/invalid order', () => {
  for (const displayOrder of ['', ' ', '-1', '0.5', '2147483648', 'abc', NaN, Infinity]) assert.ok(validate({ displayOrder }).displayOrder);
});
test('rejects malformed and non-http image URLs', () => {
  for (const thumbnailUrl of ['abc', 'ftp://example.com/a', 'javascript:alert(1)', 'https://', 'https:///a', 'https://example.com/a b']) assert.ok(validate({ thumbnailUrl }).thumbnailUrl);
  assert.deepEqual(validate({ thumbnailUrl: ' https://example.com/a.png ' }), {});
});
test('rejects unknown status and JLPT values', () => {
  assert.ok(validate({ status: 'UNKNOWN' }).status);
  assert.ok(validate({ jlptLevel: 'N6' }).jlptLevel);
});
