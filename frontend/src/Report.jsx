import { useEffect, useState } from 'react'
import { useParams, Link } from 'react-router-dom'

const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080/api').replace(/\/+$/, '')

const LEVELS = {
    LOW: { label: 'Низкий риск', badgeClass: 'risk-badge low', tone: 'low' },
    MEDIUM: { label: 'Средний риск', badgeClass: 'risk-badge medium', tone: 'medium' },
    HIGH: { label: 'Высокий риск', badgeClass: 'risk-badge high', tone: 'high' },
}

export default function Report() {
    const { id } = useParams()
    const [data, setData] = useState(null)
    const [error, setError] = useState('')
    const [showCacheTools, setShowCacheTools] = useState(false)
    const [refreshing, setRefreshing] = useState(false)

    useEffect(() => {
        let cancelled = false

        fetch(`${API}/report/${id}`)
            .then(r => { if (!r.ok) throw new Error(); return r.json() })
            .then(json => {
                if (cancelled) return
                setError('')
                setData(json)

                if (!json.aiSummary) {
                    setRefreshing(true)
                    fetch(`${API}/report/${id}/summary`, { method: 'POST' })
                        .then(r => r.ok ? r.json() : null)
                        .then(sumJson => {
                            if (!cancelled && sumJson?.summary) {
                                setData(prev => prev ? { ...prev, aiSummary: sumJson.summary } : prev)
                            }
                        })
                        .catch(() => {})
                        .finally(() => {
                            if (!cancelled) setRefreshing(false)
                        })
                }
            })
            .catch(() => {
                if (!cancelled) {
                    setData(null)
                    setError('Не удалось загрузить отчёт')
                }
            })

        return () => {
            cancelled = true
        }
    }, [id])

    async function handleClearAndRegenerate() {
        if (refreshing) return
        setRefreshing(true)
        try {
            const token = localStorage.getItem('sc_admin_token') || ''
            if (token.trim()) {
                await fetch(`${API}/summary/${id}/clear`, {
                    method: 'POST',
                    headers: { 'X-Admin-Token': token.trim() },
                })
            }

            const sumRes = await fetch(`${API}/report/${id}/summary`, { method: 'POST' })
            if (!sumRes.ok) throw new Error()
            const sumJson = await sumRes.json()

            const reportRes = await fetch(`${API}/report/${id}`)
            if (!reportRes.ok) throw new Error()
            const updated = await reportRes.json()

            setData({
                ...updated,
                aiSummary: updated.aiSummary || sumJson?.summary || '',
            })
            setShowCacheTools(false)
        } catch {
            setError('Не удалось обновить пояснение от ИИ')
        } finally {
            setRefreshing(false)
        }
    }

    if (error) {
        return (
            <div className="sc-page">
                <div className="rep-topbar">
                    <Link to="/" className="rep-back">← К списку объектов</Link>
                </div>
                <div className="sc-panel rep-card">
                    <p className="err">{error}</p>
                </div>
            </div>
        )
    }

    if (!data) {
        return (
            <div className="sc-page">
                <div className="rep-topbar">
                    <Link to="/" className="rep-back">← К списку объектов</Link>
                </div>
                <div className="sc-panel rep-card">
                    <p className="sub">Загрузка отчёта...</p>
                </div>
            </div>
        )
    }

    const lvl = LEVELS[data.level] ?? LEVELS.LOW
    const isLink = data.source && data.source.startsWith('http')

    return (
        <div className="sc-page">
            <div className="rep-topbar">
                <Link to="/" className="rep-back">← К списку объектов</Link>
                <span className="sc-tag">Отчёт по объекту #{data.id ?? id}</span>
            </div>

            <section className="sc-panel rep-header-card">
                <div className="rep-header-main">
                    <div className="sc-eyebrow">Аналитика и риски</div>
                    <h1>{data.name}</h1>
                    <p className="sub">{data.address}</p>
                    {data.developer && (
                        <p className="rep-meta">Застройщик: <b>{data.developer}</b></p>
                    )}
                </div>

                <div className={`rep-score-box rep-score-box--${lvl.tone}`}>
                    <div className={`rep-score-num rep-score-num--${lvl.tone}`}>
                        {data.score}
                    </div>
                    <span className={lvl.badgeClass}>● {lvl.label}</span>
                </div>
            </section>

            <div className="rep-grid">
                <div className="rep-col">
                    {data.facts && (
                        <section className="sc-panel rep-card">
                            <div className="rep-card-head">
                                <h2>Что известно из источников</h2>
                            </div>
                            <p className="rep-text">{data.facts}</p>
                            {data.source && (
                                <p className="src">
                                    Источник:{' '}
                                    {isLink
                                        ? <a href={data.source} target="_blank" rel="noreferrer">открыть первоисточник</a>
                                        : data.source}
                                </p>
                            )}
                        </section>
                    )}

                    <section className="sc-panel rep-card">
                        <div className="rep-card-head">
                            <h2>Почему такая оценка</h2>
                            <span className="sc-tag">{(data.reasons ?? []).length}</span>
                        </div>

                        {(!data.reasons || data.reasons.length === 0) && (
                            <p className="rep-muted">В доступных источниках замечаний не найдено.</p>
                        )}

                        <ul className="reasons">
                            {(data.reasons ?? []).map((r, i) => (
                                <li key={i}>
                                    <div className="rep-reason-top">
                                        <b>{r.text}</b>
                                        <span className="w">+{r.weight}</span>
                                    </div>
                                    <div className="src">Источник: {r.source}</div>
                                </li>
                            ))}
                        </ul>
                    </section>
                </div>

                <div className="rep-col">
                    <section className="sc-panel rep-card">
                        <div className="rep-card-head">
                            <h2>Пояснение от ИИ</h2>
                            <button
                                type="button"
                                className="chip"
                                onClick={() => setShowCacheTools(prev => !prev)}
                            >
                                {showCacheTools ? 'Скрыть кэш' : 'Кэш ИИ'}
                            </button>
                        </div>

                        <p className="rep-text">
                            {refreshing
                                ? 'Обновляем пояснение...'
                                : (data.aiSummary || 'Пояснение пока не сформировано.')}
                        </p>

                        {showCacheTools && (
                            <div className="rep-cache-box">
                                <button
                                    type="button"
                                    className="map-card-btn"
                                    disabled={refreshing}
                                    onClick={handleClearAndRegenerate}
                                >
                                    {refreshing ? 'Перегенерация...' : 'Очистить кэш и пересобрать'}
                                </button>
                            </div>
                        )}
                    </section>

                    {data.reasons && data.reasons.length > 0 && (
                        <section className="sc-panel rep-card">
                            <div className="rep-card-head">
                                <h2>Что спросить у менеджера</h2>
                            </div>
                            <ol className="rep-questions">
                                {data.reasons.map((r, i) => (
                                    <li key={i}>{r.question}</li>
                                ))}
                            </ol>
                        </section>
                    )}
                </div>
            </div>

            <p className="note">
                Оценка основана на данных из открытых источников и носит
                информационный характер. Это не юридическое заключение.
            </p>
        </div>
    )
}