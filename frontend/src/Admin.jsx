import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'

const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080/api').replace(/\/+$/, '')
const TOKEN_KEY = 'sc_admin_token'

export default function Admin() {
    const [token, setToken] = useState(() => localStorage.getItem(TOKEN_KEY) || '')
    const [pending, setPending] = useState([])
    const [sources, setSources] = useState([])
    const [statusMsg, setStatusMsg] = useState('')
    const [error, setError] = useState('')
    const [loading, setLoading] = useState(false)
    const [fetching, setFetching] = useState(false)
    const [notes, setNotes] = useState({})
    const [complexIds, setComplexIds] = useState({})

    function saveToken(nextToken) {
        setToken(nextToken)
        if (nextToken.trim()) {
            localStorage.setItem(TOKEN_KEY, nextToken.trim())
        } else {
            localStorage.removeItem(TOKEN_KEY)
        }
    }

    function authHeaders(extra = {}) {
        const headers = { ...extra }
        if (token.trim()) {
            headers['X-Admin-Token'] = token.trim()
        }
        return headers
    }

    async function loadAdminData(activeToken = token) {
        if (!activeToken.trim()) {
            setError('Введите токен администратора (X-Admin-Token), чтобы загрузить очередь модерации.')
            setPending([])
            setSources([])
            return
        }

        setLoading(true)
        setError('')
        try {
            const headers = { 'X-Admin-Token': activeToken.trim() }
            const [modRes, srcRes] = await Promise.all([
                fetch(`${API}/admin/moderation/pending`, { headers }),
                fetch(`${API}/admin/news/sources`, { headers }),
            ])

            if (!modRes.ok) {
                const txt = await modRes.text().catch(() => '')
                throw new Error(txt || `Ошибка загрузки очереди (${modRes.status})`)
            }
            if (!srcRes.ok) {
                const txt = await srcRes.text().catch(() => '')
                throw new Error(txt || `Ошибка загрузки источников (${srcRes.status})`)
            }

            const [modJson, srcJson] = await Promise.all([modRes.json(), srcRes.json()])
            setPending(Array.isArray(modJson) ? modJson : [])
            setSources(Array.isArray(srcJson) ? srcJson : [])
        } catch (e) {
            setError(e.message || 'Не удалось загрузить данные модерации')
        } finally {
            setLoading(false)
        }
    }

    useEffect(() => {
        const initialToken = localStorage.getItem(TOKEN_KEY) || ''
        if (!initialToken.trim()) return

        let active = true
        ;(async () => {
            setLoading(true)
            setError('')
            try {
                const headers = { 'X-Admin-Token': initialToken.trim() }
                const [modRes, srcRes] = await Promise.all([
                    fetch(`${API}/admin/moderation/pending`, { headers }),
                    fetch(`${API}/admin/news/sources`, { headers }),
                ])

                if (!modRes.ok) {
                    const txt = await modRes.text().catch(() => '')
                    throw new Error(txt || `Ошибка загрузки очереди (${modRes.status})`)
                }
                if (!srcRes.ok) {
                    const txt = await srcRes.text().catch(() => '')
                    throw new Error(txt || `Ошибка загрузки источников (${srcRes.status})`)
                }

                const [modJson, srcJson] = await Promise.all([modRes.json(), srcRes.json()])
                if (!active) return
                setPending(Array.isArray(modJson) ? modJson : [])
                setSources(Array.isArray(srcJson) ? srcJson : [])
            } catch (e) {
                if (!active) return
                setError(e.message || 'Не удалось загрузить данные модерации')
            } finally {
                if (active) setLoading(false)
            }
        })()

        return () => {
            active = false
        }
    }, [])

    async function handleFetchNews() {
        if (fetching) return
        setFetching(true)
        setError('')
        setStatusMsg('')
        try {
            const res = await fetch(`${API}/admin/news/fetch`, {
                method: 'POST',
                headers: authHeaders(),
            })
            if (!res.ok) {
                const txt = await res.text().catch(() => '')
                throw new Error(txt || `Ошибка запуска парсинга (${res.status})`)
            }
            const summary = await res.json()
            setStatusMsg(
                `Собрано новых статей: ${summary.newArticlesFetched ?? 0}, ` +
                `в очереди модерации: ${summary.queuedForModeration ?? 0}, ` +
                `пропущено: ${summary.skippedNonRelevant ?? 0}, ` +
                `ошибок: ${summary.errors ?? 0}`
            )
            await loadAdminData()
        } catch (e) {
            setError(e.message || 'Не удалось запустить сбор новостей')
        } finally {
            setFetching(false)
        }
    }

    async function handleApprove(item) {
        setError('')
        setStatusMsg('')
        const rawComplexId = (complexIds[item.id] ?? '').toString().trim()
        const query = rawComplexId ? `?complexId=${encodeURIComponent(rawComplexId)}` : ''
        const note = (notes[item.id] ?? '').trim()

        try {
            const res = await fetch(`${API}/admin/moderation/${item.id}/approve${query}`, {
                method: 'POST',
                headers: authHeaders({ 'Content-Type': 'application/json' }),
                body: JSON.stringify(note ? { note } : {}),
            })
            if (!res.ok) {
                const txt = await res.text().catch(() => '')
                throw new Error(txt || `Ошибка одобрения (${res.status})`)
            }
            const data = await res.json()
            setStatusMsg(
                `Элемент #${item.id} одобрен для объекта #${data.complexId} (оценка: ${data.score}, уровень: ${data.level})`
            )
            await loadAdminData()
        } catch (e) {
            setError(e.message || 'Не удалось одобрить элемент')
        }
    }

    async function handleReject(item) {
        setError('')
        setStatusMsg('')
        const note = (notes[item.id] ?? '').trim()

        try {
            const res = await fetch(`${API}/admin/moderation/${item.id}/reject`, {
                method: 'POST',
                headers: authHeaders({ 'Content-Type': 'application/json' }),
                body: JSON.stringify(note ? { note } : {}),
            })
            if (!res.ok) {
                const txt = await res.text().catch(() => '')
                throw new Error(txt || `Ошибка отклонения (${res.status})`)
            }
            setStatusMsg(`Элемент #${item.id} отклонён.`)
            await loadAdminData()
        } catch (e) {
            setError(e.message || 'Не удалось отклонить элемент')
        }
    }

    return (
        <div className="sc-page">
            <div className="rep-topbar">
                <Link to="/" className="rep-back">← На главную</Link>
                <span className="sc-tag">Модерация и новости</span>
            </div>

            <section className="sc-panel rep-header-card">
                <div className="rep-header-main">
                    <div className="sc-eyebrow">Административный раздел</div>
                    <h1>Модерация новостей и разборов ИИ</h1>
                    <p className="sub">
                        Запуск сбора новостей, проверка найденных фактов и обновление карточек объектов
                    </p>
                </div>
            </section>

            <section className="sc-panel rep-card">
                <div className="rep-card-head">
                    <h2>Доступ и сбор новостей</h2>
                    <span className="sc-tag">Источников: {sources.length}</span>
                </div>

                <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap', alignItems: 'center' }}>
                    <input
                        className="search"
                        type="password"
                        value={token}
                        onChange={e => saveToken(e.target.value)}
                        placeholder="Введите X-Admin-Token"
                        style={{ maxWidth: '320px' }}
                    />
                    <button
                        type="button"
                        className="chip active"
                        onClick={() => loadAdminData(token)}
                        disabled={loading}
                    >
                        {loading ? 'Загрузка...' : 'Обновить очередь'}
                    </button>
                    <button
                        type="button"
                        className="map-card-btn"
                        onClick={handleFetchNews}
                        disabled={fetching || !token.trim()}
                    >
                        {fetching ? 'Парсинг...' : 'Собрать и разобрать новости'}
                    </button>
                </div>

                {statusMsg && <p className="rep-text" style={{ marginTop: '10px' }}>{statusMsg}</p>}
                {error && <p className="err" style={{ marginTop: '10px' }}>{error}</p>}
            </section>

            <section className="sc-panel rep-card" style={{ marginTop: '16px' }}>
                <div className="rep-card-head">
                    <h2>Очередь на модерацию</h2>
                    <span className="sc-tag">{pending.length}</span>
                </div>

                {!loading && pending.length === 0 && !error && (
                    <p className="rep-muted">Элементов в статусе PENDING пока нет.</p>
                )}

                <ul className="reasons">
                    {pending.map(item => {
                        const matchedComplexId = item.complex?.id ?? ''
                        return (
                            <li key={item.id} style={{ display: 'block' }}>
                                <div className="rep-reason-top">
                                    <b>
                                        #{item.id} · {item.proposedComplexName || item.complex?.name || 'Объект не указан'}
                                    </b>
                                    <span className="w">вес +{item.reasonWeight ?? 0}</span>
                                </div>

                                {item.proposedAddress && (
                                    <div className="src">Адрес из новости: {item.proposedAddress}</div>
                                )}
                                <p className="rep-text" style={{ marginTop: '6px' }}>
                                    <b>Факты:</b> {item.extractedFacts}
                                </p>
                                {item.reasonText && (
                                    <p className="rep-text">
                                        <b>Замечание:</b> {item.reasonText}
                                    </p>
                                )}
                                {item.managerQuestion && (
                                    <p className="rep-muted">
                                        Вопрос менеджеру: {item.managerQuestion}
                                    </p>
                                )}
                                {item.reasonSource && (
                                    <div className="src">Источник: {item.reasonSource}</div>
                                )}

                                <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', marginTop: '10px' }}>
                                    <input
                                        className="search"
                                        placeholder={matchedComplexId ? `ID ЖК (найден: ${matchedComplexId})` : 'ID ЖК (если не привязан)'}
                                        value={complexIds[item.id] ?? matchedComplexId}
                                        onChange={e => setComplexIds(prev => ({ ...prev, [item.id]: e.target.value }))}
                                        style={{ maxWidth: '220px' }}
                                    />
                                    <input
                                        className="search"
                                        placeholder="Комментарий модератора (необязательно)"
                                        value={notes[item.id] ?? ''}
                                        onChange={e => setNotes(prev => ({ ...prev, [item.id]: e.target.value }))}
                                        style={{ flex: '1 1 220px' }}
                                    />
                                    <button
                                        type="button"
                                        className="map-card-btn"
                                        onClick={() => handleApprove(item)}
                                    >
                                        Одобрить
                                    </button>
                                    <button
                                        type="button"
                                        className="chip"
                                        onClick={() => handleReject(item)}
                                    >
                                        Отклонить
                                    </button>
                                </div>
                            </li>
                        )
                    })}
                </ul>
            </section>
        </div>
    )
}