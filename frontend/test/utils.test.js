import test from 'node:test'
import assert from 'node:assert/strict'
import { slugify, filterPages } from '../src/utils.js'

test('latin letters, diacritics and repeated separators', () => {
  assert.equal(slugify('  Đorđe & Čaša / naše ćirilice?  '), 'djordje-casa-nase-cirilice')
  assert.equal(slugify('---'), '')
})
test('path respects server limit and ends with a letter or digit', () => {
  assert.equal(slugify('x'.repeat(139) + ' y'), 'x'.repeat(139))
})
test('search title or slug inside the selected status', () => {
  const rows = [{ title: 'Sadržaj', slug: 'nas-rad', status: 'CHANGED' },
    { title:'Rad', slug:'rad', status:'DRAFT' }]
  assert.deepEqual(filterPages(rows, 'CHANGED', ' RAD '), [rows[0]])
  assert.deepEqual(filterPages(rows, '', 'SADRŽAJ'), [rows[0]])
  assert.equal(filterPages(rows, 'PUBLISHED', '').length, 0)
})
