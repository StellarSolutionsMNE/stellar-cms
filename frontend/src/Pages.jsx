import { useEffect, useRef, useState } from 'react'
import Markdown from 'react-markdown'
import {
  Bold, ChevronRight, Eye, FilePlus2, FileText, Heading2, Italic,
  Link2, List, PencilLine, Plus, Search, Send, Trash2
} from 'lucide-react'
import { Dialog, Heading, useList } from './Common'
import { date, filterPages, slugify, states } from './utils'
import { request } from './api'

const blank = { title: '', slug: '', body: '' }
const tools = [
  ['Podnaslov', Heading2, '## ', '', 'Podnaslov'],
  ['Podebljano', Bold, '**', '**', 'tekst'],
  ['Kurziv', Italic, '*', '*', 'tekst'],
  ['Lista', List, '- ', '', 'Stavka'],
  ['Veza', Link2, '[', '](https://)', 'Tekst veze']
]

function Editor({ path, page, owner, close, finish }) {
  const [title, setTitle] = useState(page.title)
  const [slug, setSlug] = useState(page.slug)
  const [automatic, setAutomatic] = useState(!page.id)
  const [body, setBody] = useState(page.body)
  const [preview, setPreview] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const textarea = useRef(null)
  const dirty = page.title !== title || page.body !== body || page.slug !== slug
  const published = Boolean(page.publishedAt)
  useEffect(() => {
    if (!dirty) return
    function warn(e) { e.preventDefault(); e.returnValue = true }
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirty])

  function cancel() {
    if (!dirty || window.confirm('Odbaciti nesačuvane izmjene?')) close()
  }

  function format(start, end, sample) {
    const area = textarea.current
    const { selectionStart: a, selectionEnd: b } = area
    const selected = body.slice(a, b) || sample
    const prefix = !end && a > 0 && body[a-1] !== '\n' ? '\n' + start : start
    setBody(body.slice(0, a) + prefix + selected + end + body.slice(b))
    requestAnimationFrame(() => {
      area.focus()
      area.setSelectionRange(a + prefix.length, a + prefix.length + selected.length)
    })
  }

  async function run(task, message) {
    setBusy(true)
    setError('')
    try { await task(); finish(message) }
    catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }

  function save(event) {
    event.preventDefault()
    const publish = event.nativeEvent.submitter?.value === 'publish'
    if (!title.trim()) return setError('Unesi naslov stranice.')
    if (!/^[a-z0-9]+(-[a-z0-9]+)*$/.test(slug)) return setError('Za putanju koristi mala slova od a do z, brojeve i crtice između riječi.')
    if (body.length > 100000) return setError('Sadržaj može imati do 100.000 znakova.')
    if (publish && !body.trim()) return setError('Dodaj sadržaj prije objave.')
    const input = { title: title.trim(), slug, body, version: page.version, publish }
    run(() => page.id ? request(path + '/' + page.id, 'PUT', input) : request(path, 'POST', input),
      publish ? 'Stranica je objavljena.' : 'Nacrt je sačuvan.')
  }

  function remove() {
    const question = published ? 'Povući objavu sa sajta i zadržati nacrt?' : 'Trajno izbrisati ovaj nacrt?'
    if (!window.confirm(question)) return
    const url = path + '/' + page.id + (published ? '/publication' : '') + '?version=' + page.version
    run(() => request(url, 'DELETE'), published ? 'Objava je povučena.' : 'Nacrt je izbrisan.')
  }

  return <Dialog title={page.id ? 'Uredi stranicu' : 'Nova stranica'} wide close={cancel} busy={busy}>
    <form onSubmit={save} className="editor">
      <div className="split">
        <label>Naslov
          <input required maxLength={160} autoFocus placeholder="O nama" value={title}
            onChange={e => { setTitle(e.target.value); if (automatic) setSlug(slugify(e.target.value)) }}/>
        </label>
        <label>URL putanja
          <span className="input-icon"><span>/</span>
            <input required maxLength={140} value={slug} placeholder="o-nama"
              onChange={e => { setAutomatic(false); setSlug(e.target.value) }}/>
          </span>
        </label>
      </div>
      <div className="edit-body">
        <div className="toolbar">
          {!preview && tools.map(([label, Icon, start, end, sample]) =>
            <button key={label} type="button" className="icon" title={label} aria-label={label}
              onClick={() => format(start, end, sample)}><Icon/></button>)}
          <button type="button" className="link" onClick={() => setPreview(!preview)}>
            {preview ? <><PencilLine/>Uređivanje</> : <><Eye/>Pregled</>}
          </button>
        </div>
        {preview ? <article className="preview">
          <h1>{title || 'Bez naslova'}</h1>
          <Markdown skipHtml components={{ img: () => null, a: props => <a href={props.href} target="_blank" rel="noopener noreferrer">{props.children}</a> }}>
            {body || 'Još nema sadržaja.'}
          </Markdown>
        </article> : <textarea ref={textarea} aria-label="Sadržaj" placeholder="Napiši sadržaj stranice…"
          maxLength={100000} value={body} onChange={e => setBody(e.target.value)}/>}
      </div>
      <div className="hint">
        <span>{published ? 'Na sajtu je trenutno /' + page.publishedSlug + '. Snimanje nacrta ne mijenja objavu.' : 'Sadržaj podržava Markdown.'}</span>
        <span>{body.trim() ? body.trim().split(/\s+/).length : 0} riječi</span>
      </div>
      {error && <p role="alert">{error}</p>}
      <footer>
        {page.id && (published || owner) && <button className="danger" disabled={busy || dirty} type="button"
          onClick={remove}>{published ? 'Povuci objavu' : <><Trash2/> Izbriši</>}</button>}
        <div>
          <button className="secondary" type="submit" value="draft" disabled={busy || (page.id && !dirty)}>Sačuvaj nacrt</button>
          <button className="primary" type="submit" value="publish" disabled={busy || (page.status === 'PUBLISHED' && !dirty)}>
            <Send/>{published ? 'Objavi izmjene' : 'Objavi'}
          </button>
        </div>
      </footer>
    </form>
  </Dialog>
}

export default function Pages({ base, owner, notify }) {
  const path = base + '/pages'
  const { rows, reload, notice } = useList(path)
  const [query, setQuery] = useState('')
  const [filter, setFilter] = useState('')
  const [page, setPage] = useState(null)
  const [error, setError] = useState('')
  const [opening, setOpening] = useState(false)
  const visible = filterPages(rows || [], filter, query)
  async function open(id) {
    setError('')
    setOpening(true)
    try { setPage(await request(path + '/' + id)) }
    catch (e) { setError(e.message) }
    finally { setOpening(false) }
  }
  function finish(message) {
    setPage(null)
    setQuery('')
    setFilter('')
    reload()
    notify(message)
  }

  return <>
    <Heading title="Stranice" description="Uređuj nacrte i odaberi šta će biti vidljivo na sajtu.">
      <button className="primary" disabled={opening} onClick={() => setPage(blank)}><Plus/>Nova stranica</button>
    </Heading>
    {notice}
    {error && <p role="alert">{error}</p>}
    {rows?.length === 0 && <section className="panel empty">
      <div className="papers"><FilePlus2/></div>
      <h2>Kreiraj prvu stranicu</h2>
      <p>Počni od naslova i teksta. Nacrt je vidljiv samo članovima sajta.</p>
      <button className="secondary" onClick={() => setPage(blank)}><PencilLine/>Počni da pišeš</button>
    </section>}
    {rows?.length > 0 && <>
      <div className="filters">
        <div className="tabs">
          {Object.entries({'':'Sve', ...states}).map(([key,label]) =>
            <button key={key} aria-pressed={key === filter} onClick={() => setFilter(key)}>
              {label}<span>{rows.filter(r => !key || r.status === key).length}</span>
            </button>)}
        </div>
        <span className="input-icon"><Search/><input type="search" value={query} aria-label="Pretraga"
          placeholder="Pronađi stranicu" onChange={e => setQuery(e.target.value)}/></span>
      </div>
      <section className="panel page-list" aria-label="Lista stranica">
        {visible.length ? <>
          <div className="page-line labels"><span>Stranica</span><span>Status</span><span>Posljednja izmjena</span></div>
          {visible.map(item => <button className="page-line row" disabled={opening} key={item.id} onClick={() => open(item.id)}>
            <span className="row-name"><span className="tile"><FileText/></span>
              <span className="truncate">{item.title}<small>/{item.slug}</small></span></span>
            <span className={'badge ' + item.status}>{states[item.status]}</span>
            <span className="time truncate">{date(item.updatedAt)}<small>{item.updatedBy}</small></span>
            <ChevronRight/>
          </button>)}
        </> : <div className="empty"><h2>Nema rezultata</h2>
          <button className="link" onClick={() => { setFilter(''); setQuery('') }}>Ukloni filtere</button></div>}
      </section>
    </>}
    {page && <Editor path={path} owner={owner} page={page} close={() => setPage(null)} finish={finish}/>}
  </>
}
