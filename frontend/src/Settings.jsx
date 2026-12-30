import { useState } from 'react'
import { Braces, Copy, KeyRound, UserPlus } from 'lucide-react'
import { AddForm, Dialog, Heading, useList } from './Common'
import { request } from './api'
import { date, initials } from './utils'

function Remove({ label, path, question, done }) {
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function remove() {
    if (!window.confirm(question)) return
    setBusy(true)
    try { await request(path, 'DELETE'); done() }
    catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }
  return <div><button className="danger" disabled={busy} onClick={remove}>{label}</button>
    {error && <p role="alert">{error}</p>}</div>
}

export function Members({ base, notify }) {
  const path = base + '/members'
  const { rows, reload, notice } = useList(path)
  async function add(email) {
    await request(path, 'POST', { email })
    reload()
    notify('Urednik je dodat.')
  }
  return <>
    <Heading title="Članovi" description="Odredi ko može uređivati i objavljivati stranice ovog sajta."/>
    <section className="panel inset">
      <AddForm type="email" maxLength={254} label="E-mail registrovanog korisnika" placeholder="urednik@kompanija.me"
        submit={add} action={<><UserPlus/>Dodaj urednika</>}/>
      <p className="small">Urednik može sačuvati nacrt, objaviti ili povući stranicu. Samo vlasnik briše stranice i upravlja pristupom.</p>
    </section>
    {notice}
    {rows && <section className="panel">{rows.map(member => <div className="setting-row" key={member.id}>
      <span className="avatar">{initials(member.displayName)}</span>
      <span className="truncate">{member.displayName}<small>{member.email}</small></span>
      <span>{member.role === 'OWNER' ? 'Vlasnik' : 'Urednik'}</span>
      {member.role === 'EDITOR' && <Remove path={path + '/' + member.id} label="Ukloni"
        question={'Ukloniti pristup za ' + member.email + '?'} done={() => { reload(); notify('Pristup je uklonjen.') }}/>}
    </div>)}</section>}
  </>
}

export function Integrations({ base, notify }) {
  const path = base + '/keys'
  const { rows, reload, notice } = useList(path)
  const [secret, setSecret] = useState('')
  const [fallback, setFallback] = useState(false)
  async function generate(label) {
    const result = await request(path, 'POST', { label })
    setSecret(result.token)
    setFallback(false)
    reload()
  }
  async function copy() {
    try { await navigator.clipboard.writeText(secret); setFallback('Ključ je kopiran.') }
    catch { setFallback('Označi ključ i kopiraj ga ručno.') }
  }
  return <>
    <Heading title="Integracije" description="Poveži sajt ili aplikaciju sa objavljenim sadržajem."/>
    <section className="panel inset">
      <AddForm label="Naziv API ključa" placeholder="Next.js • produkcija" submit={generate}
        action={<><KeyRound/>Kreiraj ključ</>}/>
      <p className="small">Svaki ključ omogućava čitanje objavljenih stranica samo ovog sajta. Čuvaj ga na serveru.</p>
    </section>
    {notice}
    {rows && <section className="panel">
      {rows.length === 0 && <p className="inset">Još nema aktivnih ključeva.</p>}
      {rows.map(key => <div key={key.id} className="setting-row">
        <span className="tile"><KeyRound/></span>
        <span className="truncate">{key.label}<small>{key.prefix}… · {date(key.createdAt)}</small></span>
        <Remove label="Opozovi" question={'Opozvati pristup za ' + key.label + '?'} path={path + '/' + key.id}
          done={() => { reload(); notify('Ključ je opozvan.') }}/>
      </div>)}
    </section>}
    <section className="api-example">
      <h2><Braces/> Čitanje preko API-ja</h2>
      <p>Pošalji ključ u zaglavlju zahtjeva. Za sadržaj jedne stranice dodaj njenu putanju.</p>
      <pre>{'GET ' + window.location.origin + '/api/v1/delivery/pages\nAuthorization: Bearer <API_KLJUČ>\n\nGET /api/v1/delivery/pages/o-nama'}</pre>
    </section>
    {secret && <Dialog close={() => setSecret('')} title="Sačuvaj API ključ">
      <p>Ključ je vidljiv samo sada. Sačuvaj ga kao tajnu u serverskoj aplikaciji.</p>
      <code className="secret">{secret}</code>
      {fallback && <p role="status">{fallback}</p>}
      <div className="actions"><button className="secondary" onClick={copy}><Copy/> Kopiraj</button>
        <button className="primary" onClick={() => setSecret('')}>Završi</button></div>
    </Dialog>}
  </>
}
