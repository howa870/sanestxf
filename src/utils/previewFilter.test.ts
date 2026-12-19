import test from 'node:test';
import assert from 'node:assert/strict';
import { DEMO_DM_ENTRIES, SAFSATA_SECTIONS } from '../data/safsataData';
import { filterDmEntries, filterSections, getPalette } from './previewFilter';

test('filterSections returns all 8 sections for empty query', () => {
  const result = filterSections(SAFSATA_SECTIONS, '   ', 'ar');
  assert.equal(result.length, 8);
});

test('filterSections filters Arabic rows by title and description', () => {
  const result = filterSections(SAFSATA_SECTIONS, 'الشبح', 'ar');
  assert.equal(result.length, 1);
  assert.equal(result[0].section.id, 'privacy');
  assert.equal(result[0].rows[0].id, 'ghost');
});

test('filterSections returns empty array when nothing matches', () => {
  const result = filterSections(SAFSATA_SECTIONS, 'zzzz-not-found', 'en');
  assert.equal(result.length, 0);
});

test('filterDmEntries filters deleted and edited entries', () => {
  assert.equal(filterDmEntries(DEMO_DM_ENTRIES, 'all').length, 3);
  assert.equal(filterDmEntries(DEMO_DM_ENTRIES, 'deleted').length, 2);
  assert.equal(filterDmEntries(DEMO_DM_ENTRIES, 'edited').length, 1);
});

test('getPalette returns exact dark and light tokens from colors.xml', () => {
  const dark = getPalette('dark');
  const light = getPalette('light');
  assert.equal(dark.bg, '#000000');
  assert.equal(dark.card, '#1C1C1E');
  assert.equal(dark.accent, '#0A84FF');
  assert.equal(light.bg, '#F2F2F7');
  assert.equal(light.card, '#FFFFFF');
  assert.equal(light.accent, '#007AFF');
});
