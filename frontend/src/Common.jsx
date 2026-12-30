import { useEffect, useRef, useState } from 'react'
import { X } from 'lucide-react'
import { request } from './api'

export function Dialog({ title, close, children, wide=false, busy=false }) {
  const ref = useRef(null)
  useEffect(() => {
    const element = ref.current
    element.showModal()
    return () => element.close()
  }, [])
  return <dialog className={wide ? 'wide' : ''} ref={ref} aria-labelledby="dialog-title"
    onCancel={e => { e.preventDefault(); if (!busy) close() }}>
    <header><h2 id="dialog-title">{title}</h2>
      <button type="button" className="icon" disabled={busy} onClick={close} aria-label="Zatvori"><X/></button>
    </header>{children}
  </dialog>
}

export function Heading({ title, description, children }) {
  return <header className="heading"><div><h1>{title}</h1><p>{description}</p></div>{children}</header>
}

export function useList(path) {
  const [rows, setRows] = useState(null)
  const [error, setError] = useState('')
  const [revision, setRevision] = useState(0)
  const reload = () => setRevision(n => n + 1)
  useEffect(() => {
    let active = true
    setError('')
    request(path).then(data => { if (active) setRows(data) })
      .catch(e => { if (active) setError(e.message) })
    return () => { active = false }
  }, [path, revision])
  const notice = error ? <p role="alert">{error} <button className="link" onClick={reload}>Pokušaj ponovo</button></p>
    : !rows ? <p role="status">Učitavam…</p> : null
  return { rows, reload, notice }
}

export function AddForm({ label, placeholder, type='text', maxLength=80, submit, action, children }) {
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function handle(e) {
    e.preventDefault()
    const form = e.currentTarget
    const value = form.elements.valueInput.value.trim()
    if (!value) return setError('Unesi vrijednost.')
    setBusy(true)
    setError('')
    try { await submit(value); form.reset() }
    catch (ex) { setError(ex.message) }
    finally { setBusy(false) }
  }
  return <form className="add" onSubmit={handle}>
    {children}
    <div><label>{label}
      <input name="valueInput" type={type} required maxLength={maxLength} placeholder={placeholder} />
    </label><button disabled={busy} className="primary">{busy ? 'Sačekaj…' : action}</button></div>
    {error && <p role="alert">{error}</p>}
  </form>
}
