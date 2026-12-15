import { useEffect, useState } from 'react'
import { useParams, Link } from 'react-router-dom'

const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080/api').replace(/\/+$/, '')

const LEVELS = {
    LOW: { label: 'Низкий риск', color: '#2e9e5b' },
    MEDIUM: { label: 'Средний риск', color: '#e0a21a' },
    HIGH: { label: 'Высокий риск', color: '#d6453d' },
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
                    fetch(`${API}/summary/${id}`, { method: 'POST' })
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
            const clearRes = await fetch(`${API}/summary/${id}/clear`, { method: 'POST' })
            if (!clearRes.ok) throw new Error()

            const reportRes = await fetch(`${API}/report/${id}`)
            if (!reportRes.ok) throw new Error()

            const updated = await reportRes.json()
            setData(updated)
            setShowCacheTools(false)
        } catch {
            setError('Не удалось обновить пояснение от ИИ')
        } finally {
            setRefreshing(false)
        }
    }

    if (error) return <p className="err">{error}</p>
    if (!data) return <p>Загрузка...</p>

    const lvl = LEVELS[data.level] ?? LEVELS.LOW
    const isLink = data.source && data.source.startsWith('http')

    return (
        <div>
            <Link to="/">← К списку</Link>
            <h1>{data.name}</h1>
            <p className="sub">{data.address}</p>
            {data.developer && <p className="sub">Застройщик: {data.developer}</p>}

            <div className="badge" style={{ background: lvl.color }}>
                <div className="score">{data.score}</div>
                <div>{lvl.label}</div>
            </div>

            {data.facts && (
                <>
                    <h2>Что известно из источников</h2>
                    <p className="facts">{data.facts}</p>
                    <p className="src">
                        Источник:{' '}
                        {isLink
                            ? <a href={data.source} target="_blank" rel="noreferrer">открыть первоисточник</a>
                            : data.source}
                    </p>
                </>
            )}

            <h2>Почему такая оценка</h2>
            {(!data.reasons || data.reasons.length === 0) && (
                <p>В доступных источниках замечаний не найдено.</p>
            )}
            <ul className="reasons">
                {(data.reasons ?? []).map((r, i) => (
                    <li key={i}>
                        <div><b>{r.text}</b> <span className="w">+{r.weight}</span></div>
                        <div className="src">Источник: {r.source}</div>
                    </li>
                ))}
            </ul>

            {data.reasons && data.reasons.length > 0 && (
                <>
                    <h2>Что спросить у менеджера</h2>
                    <ol className="questions">
                        {data.reasons.map((r, i) => <li key={i}>{r.question}</li>)}
                    </ol>
                </>
            )}

            <h2>Пояснение от ИИ</h2>
            <p className="ai-summary">
                {refreshing
                    ? 'Обновляем пояснение...'
                    : (data.aiSummary || 'Пояснение пока не сформировано.')}
            </p>

            <div className="cache-tools">
                <button
                    type="button"
                    className="link-btn"
                    onClick={() => setShowCacheTools(prev => !prev)}
                >
                    {showCacheTools ? 'Скрыть управление кэшем' : 'Кэш ИИ'}
                </button>

                {showCacheTools && (
                    <div className="cache-panel">
                        <button
                            type="button"
                            disabled={refreshing}
                            onClick={handleClearAndRegenerate}
                        >
                            {refreshing ? 'Перегенерация...' : 'Очистить кэш и сгенерировать заново'}
                        </button>
                    </div>
                )}
            </div>

            <p className="note">
                Оценка основана на данных из открытых источников и носит
                информационный характер. Это не юридическое заключение.
            </p>
        </div>
    )
}