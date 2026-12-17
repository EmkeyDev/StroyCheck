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

    const [sourceName, setSourceName] = useState('')
    const [sourceUrl, setSourceUrl] = useState('')
    const [sourceType, setSourceType] = useState('RSS')
    const [addingSource, setAddingSource] = useState(false)
    const [deletingSourceId, setDeletingSourceId] = useState(null)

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
            setError('Введите X-Admin-Token, чтобы загрузить очередь и источники новостей.')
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
                `Новых статей: ${summary.newArticlesFetched ?? 0} · ` +
                `В очереди: ${summary.queuedForModeration ?? 0} · ` +
                `Пропущено: ${summary.skippedNonRelevant ?? 0} · ` +
                `Ошибок: ${summary.errors ?? 0}`
            )
            await loadAdminData()
        } catch (e) {
            setError(e.message || 'Не удалось запустить сбор новостей')
        } finally {
            setFetching(false)
        }
    }

    async function handleAddSource(e) {
        e.preventDefault()
        if (addingSource || !sourceName.trim() || !sourceUrl.trim()) return

        setAddingSource(true)
        setError('')
        setStatusMsg('')
        try {
            const res = await fetch(`${API}/admin/news/sources`, {
                method: 'POST',
                headers: authHeaders({ 'Content-Type': 'application/json' }),
                body: JSON.stringify({
                    name: sourceName.trim(),
                    url: sourceUrl.trim(),
                    sourceType,
                    active: true,
                }),
            })
            if (!res.ok) {
                const txt = await res.text().catch(() => '')
                throw new Error(txt || `Ошибка добавления источника (${res.status})`)
            }
            setSourceName('')
            setSourceUrl('')
            setStatusMsg('Источник добавлен.')
            await loadAdminData()
        } catch (err) {
            setError(err.message || 'Не удалось добавить источник')
        } finally {
            setAddingSource(false)
        }
    }

    async function handleDeleteSource(src) {
        if (deletingSourceId !== null) return
        if (!window.confirm(`Удалить источник «${src.name}»?`)) return

        setDeletingSourceId(src.id)
        setError('')
        setStatusMsg('')
        try {
            const res = await fetch(`${API}/admin/news/sources/${src.id}`, {
                method: 'DELETE',
                headers: authHeaders(),
            })
            if (!res.ok) {
                const txt = await res.text().catch(() => '')
                throw new Error(txt || `Ошибка удаления источника (${res.status})`)
            }
            setStatusMsg(`Источник «${src.name}» удалён.`)
            await loadAdminData()
        } catch (err) {
            setError(err.message || 'Не удалось удалить источник')
        } finally {
            setDeletingSourceId(null)
        }
    }

    async function handleApprove(item) {
        setError('')
        setStatusMsg('')
        const rawComplexId = (complexIds[item.id] ?? item.complex?.id ?? '').toString().trim()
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
                `Элемент #${item.id} одобрен для ЖК #${data.complexId} · Оценка: ${data.score} (${data.level})`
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

            <section className="sc-panel rep-header-card adm-hero">
                <div className="rep-header-main">
                    <div className="sc-eyebrow">Административный раздел</div>
                    <h1>Модерация новостей и разборов ИИ</h1>
                    <p className="sub">
                        Сбор публикаций, проверка извлечённых фактов и обновление оценок риска по ЖК
                    </p>
                </div>

                <div className="adm-stats">
                    <div className="adm-stat-box">
                        <span className="adm-stat-num">{pending.length}</span>
                        <span className="adm-stat-label">В очереди</span>
                    </div>
                    <div className="adm-stat-box">
                        <span className="adm-stat-num">{sources.length}</span>
                        <span className="adm-stat-label">Источников</span>
                    </div>
                </div>
            </section>

            <section className="sc-panel rep-card adm-bar">
                <div className="adm-bar-row">
                    <input
                        className="search adm-token-input"
                        type="password"
                        value={token}
                        onChange={e => saveToken(e.target.value)}
                        placeholder="X-Admin-Token"
                    />
                    <div className="adm-bar-actions">
                        <button
                            type="button"
                            className="chip"
                            onClick={() => loadAdminData(token)}
                            disabled={loading}
                        >
                            {loading ? 'Загрузка...' : 'Обновить'}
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
                </div>

                {statusMsg && <div className="adm-banner adm-banner--ok">{statusMsg}</div>}
                {error && <div className="adm-banner adm-banner--err">{error}</div>}
            </section>

            <div className="adm-grid">
                <section className="sc-panel rep-card">
                    <div className="rep-card-head">
                        <h2>Очередь на модерацию</h2>
                        <span className="sc-tag">{pending.length}</span>
                    </div>

                    {!loading && pending.length === 0 && (
                        <p className="rep-muted">
                            {token.trim()
                                ? 'Элементов в статусе PENDING пока нет.'
                                : 'Укажите токен сверху, чтобы увидеть очередь разборов.'}
                        </p>
                    )}

                    <ul className="reasons">
                        {pending.map(item => {
                            const matchedComplexId = item.complex?.id ?? ''
                            return (
                                <li key={item.id} className="adm-item">
                                    <div className="rep-reason-top">
                                        <b>
                                            #{item.id} · {item.proposedComplexName || item.complex?.name || 'Объект не определён'}
                                        </b>
                                        <span className="w">+{item.reasonWeight ?? 0}</span>
                                    </div>

                                    {item.proposedAddress && (
                                        <div className="src">Адрес: {item.proposedAddress}</div>
                                    )}

                                    <p className="rep-text adm-copy">
                                        <b>Факты:</b> {item.extractedFacts}
                                    </p>

                                    {item.reasonText && (
                                        <p className="rep-text adm-copy">
                                            <b>Замечание:</b> {item.reasonText}
                                        </p>
                                    )}

                                    {item.managerQuestion && (
                                        <p className="rep-muted adm-copy">
                                            Вопрос менеджеру: {item.managerQuestion}
                                        </p>
                                    )}

                                    {item.reasonSource && (
                                        <div className="src">Источник: {item.reasonSource}</div>
                                    )}

                                    <div className="adm-item-controls">
                                        <input
                                            className="search adm-id-input"
                                            placeholder={matchedComplexId ? `ЖК #${matchedComplexId}` : 'ID ЖК'}
                                            value={complexIds[item.id] ?? matchedComplexId}
                                            onChange={e => setComplexIds(prev => ({ ...prev, [item.id]: e.target.value }))}
                                        />
                                        <input
                                            className="search adm-note-input"
                                            placeholder="Заметка модератора"
                                            value={notes[item.id] ?? ''}
                                            onChange={e => setNotes(prev => ({ ...prev, [item.id]: e.target.value }))}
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

                <aside className="sc-panel rep-card">
                    <div className="rep-card-head">
                        <h2>Источники новостей</h2>
                        <span className="sc-tag">{sources.length}</span>
                    </div>

                    <form className="adm-source-form" onSubmit={handleAddSource}>
                        <input
                            className="search"
                            value={sourceName}
                            onChange={e => setSourceName(e.target.value)}
                            placeholder="Название (например, 24.kg)"
                        />
                        <input
                            className="search"
                            value={sourceUrl}
                            onChange={e => setSourceUrl(e.target.value)}
                            placeholder="URL ленты или страницы"
                        />
                        <div className="adm-source-foot">
                            <select
                                className="chip adm-select"
                                value={sourceType}
                                onChange={e => setSourceType(e.target.value)}
                            >
                                <option value="RSS">RSS</option>
                                <option value="WEB">WEB</option>
                                <option value="MANUAL">MANUAL</option>
                            </select>
                            <button
                                type="submit"
                                className="map-card-btn"
                                disabled={addingSource || !token.trim() || !sourceName.trim() || !sourceUrl.trim()}
                            >
                                {addingSource ? 'Сохранение...' : '+ Добавить'}
                            </button>
                        </div>
                    </form>

                    {sources.length === 0 ? (
                        <p className="rep-muted" style={{ marginTop: '12px' }}>
                            Источники пока не добавлены.
                        </p>
                    ) : (
                        <ul className="adm-sources-list">
                            {sources.map(src => (
                                <li key={src.id} className="adm-source-card">
                                    <div className="adm-source-top">
                                        <b>{src.name}</b>
                                        <div className="adm-source-actions">
                                            <span className="sc-tag">{src.sourceType || 'RSS'}</span>
                                            <button
                                                type="button"
                                                className="chip adm-btn-danger"
                                                onClick={() => handleDeleteSource(src)}
                                                disabled={deletingSourceId === src.id || !token.trim()}
                                            >
                                                {deletingSourceId === src.id ? 'Удаление...' : 'Удалить'}
                                            </button>
                                        </div>
                                    </div>
                                    <div className="src adm-source-url">{src.url}</div>
                                    {src.lastError && (
                                        <div className="err adm-source-err">{src.lastError}</div>
                                    )}
                                </li>
                            ))}
                        </ul>
                    )}
                </aside>
            </div>
        </div>
    )
}