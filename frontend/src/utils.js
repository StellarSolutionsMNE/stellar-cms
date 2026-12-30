export const states = {
  DRAFT: 'Nacrt',
  PUBLISHED: 'Objavljeno',
  CHANGED: 'Izmijenjeno'
}

export function slugify(value) {
  return value.toLowerCase().replaceAll('đ', 'dj').normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '').replace(/[^a-z0-9]+/g, '-')
    .slice(0, 140).replace(/^-|-$/g, '')
}

export function filterPages(rows, state, query) {
  const term = query.trim().toLowerCase()
  return rows.filter(row => (!state || row.status === state)
    && (row.title.toLowerCase().includes(term) || row.slug.includes(term)))
}

export function initials(name) {
  return name.trim().split(/\s+/).map(part => part[0]).slice(0, 2).join('').toUpperCase()
}

export function date(iso) {
  return new Intl.DateTimeFormat('sr-Latn-ME', {
    day:'2-digit', month:'2-digit', year:'numeric', hour:'2-digit', minute:'2-digit'
  }).format(new Date(iso))
}
