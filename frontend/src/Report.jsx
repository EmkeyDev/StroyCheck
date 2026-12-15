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

    useEffect(() => {
        fetch(`${API}/report/${id}`)
            .then(r => { if (!r.ok) throw new Error(); return r.json() })
            .then(setData)
            .catch(() => setError('Не удалось загрузить отчёт'))
    }, [id])

    if (error) return <p className="err">{error}</p>
    if (!data) return <p>Загрузка...</p>

    const lvl = LEVELS[data.level]

    return (
        <div>
            <Link to="/">← Новый поиск</Link>
            <h1>{data.name}</h1>
            <p className="sub">Застройщик: {data.developer}</p>

            <div className="badge" style={{ background: lvl.color }}>
                <div className="score">{data.score}</div>
                <div>{lvl.label}</div>
            </div>

            <h2>Почему так</h2>
            {data.reasons.length === 0 && <p>Рисков в базе не найдено.</p>}
            <ul className="reasons">
                {data.reasons.map((r, i) => (
                    <li key={i}>
                        <div><b>{r.text}</b> <span className="w">+{r.weight}</span></div>
                        <div className="src">Источник: {r.source}</div>
                    </li>
                ))}
            </ul>

            {data.reasons.length > 0 && (
                <>
                    <h2>Что спросить у менеджера</h2>
                    <ol className="questions">
                        {data.reasons.map((r, i) => <li key={i}>{r.question}</li>)}
                    </ol>
                </>
            )}

            <p className="note">
                Оценка основана на данных из открытых источников и носит
                информационный характер. Это не юридическое заключение.
            </p>
        </div>
    )
}