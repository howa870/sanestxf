import type { DmDemoEntry, PreviewLang, PreviewRow, PreviewSection, PreviewTheme } from '../data/safsataData';

export interface FilteredSection {
  section: PreviewSection;
  rows: PreviewRow[];
}

export function filterSections(
  sections: PreviewSection[],
  query: string,
  lang: PreviewLang,
): FilteredSection[] {
  const q = query.trim().toLowerCase();
  if (!q) {
    return sections.map((section) => ({ section, rows: section.rows }));
  }
  const results: FilteredSection[] = [];
  for (const section of sections) {
    const rows = section.rows.filter((row) => {
      const title = row.title[lang].toLowerCase();
      const desc = row.desc?.[lang].toLowerCase() ?? '';
      return title.includes(q) || desc.includes(q);
    });
    if (rows.length > 0) {
      results.push({ section, rows });
    }
  }
  return results;
}

export function filterDmEntries(
  entries: DmDemoEntry[],
  filter: 'all' | 'deleted' | 'edited',
): DmDemoEntry[] {
  if (filter === 'all') return entries;
  return entries.filter((entry) => entry.kind === filter);
}

export function getPalette(theme: PreviewTheme) {
  if (theme === 'dark') {
    return {
      bg: '#000000',
      card: '#1C1C1E',
      surface: '#2C2C2E',
      divider: '#38383A',
      text: '#FFFFFF',
      sub: '#98989F',
      accent: '#0A84FF',
      switchOn: '#30D158',
      switchOff: '#39393D',
      danger: '#FF453A',
      cardBorder: 'rgba(255,255,255,0.14)',
    };
  }
  return {
    bg: '#F2F2F7',
    card: '#FFFFFF',
    surface: '#E5E5EA',
    divider: '#C6C6C8',
    text: '#000000',
    sub: '#6C6C70',
    accent: '#007AFF',
    switchOn: '#34C759',
    switchOff: '#E9E9EB',
    danger: '#FF3B30',
    cardBorder: 'rgba(0,0,0,0.08)',
  };
}
