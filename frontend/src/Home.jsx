import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'

const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080/api').replace(/\/+$/, '')

const LEVELS = {
    LOW: { label: 'Низкий', color: '#2e9e5b' },
    MEDIUM: { label: 'Средний', color: '#e0a21a' },
    HIGH: { label: 'Высокий', color: '#d6453d' },
}

const FILTERS = [
    { key: 'ALL', label: 'Все' },
    { key: 'LOW', label: '🟢 Низкий' },
    { key: 'MEDIUM', label: '🟡 Средний' },
    { key: 'HIGH', label: '🔴 Высокий' },
]

export default function Home() {
    const [items, setItems] = useState([])
    const [q, setQ] = useState('')
    const [filter, setFilter] = useState('ALL')
    const [error, setError] = useState('')
    const navigate = useNavigate()

    useEffect(() => {
        fetch(`${API}/complexes`)
            .then(r => { if (!r.ok) throw new Error(); return r.json() })
            .then(setItems)
            .catch(() => setError('Не удалось связаться с сервером. Запущен ли бэкенд?'))
    }, [])

    const text = q.trim().toLowerCase()
    const shown = items
        .filter(c => filter === 'ALL' || c.level === filter)
        .filter(c => !text || `${c.name} ${c.address ?? ''}`.toLowerCase().includes(text))
        .sort((a, b) => b.score - a.score)

    return (
        <div>
            <h1>Проверка новостройки</h1>
            <p className="sub">Найдите ЖК по названию или адресу и узнайте риск перед покупкой</p>

            <input
                className="search"
                value={q}
                onChange={e => setQ(e.target.value)}
                placeholder="Название или улица, например: Курчатова"
            />

            <div className="filters">
                {FILTERS.map(f => (
                    <button
                        key={f.key}
                        className={filter === f.key ? 'chip active' : 'chip'}
                        onClick={() => setFilter(f.key)}
                    >
                        {f.label}
                    </button>
                ))}
            </div>

            {error && <p className="err">{error}</p>}
            <p className="count">Найдено: {shown.length}</p>

            <ul className="list">
                {shown.map(c => (
                    <li key={c.id} onClick={() => navigate(`/report/${c.id}`)}>
                        <div className="info">
                            <b>{c.name}</b>
                            <span>{c.address}</span>
                        </div>
                        <div className="pill" style={{ background: LEVELS[c.level].color }}>
                            {LEVELS[c.level].label}
                        </div>
                    </li>
                ))}
            </ul>
        </div>
    )
}