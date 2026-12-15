import { useState } from 'react'
import { useNavigate } from 'react-router-dom'

const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080/api').replace(/\/+$/, '')

export default function Home() {
    const [q, setQ] = useState('')
    const [results, setResults] = useState([])
    const [searched, setSearched] = useState(false)
    const [error, setError] = useState('')
    const navigate = useNavigate()

    async function search(e) {
        e.preventDefault()
        setError('')
        try {
            const res = await fetch(`${API}/search?q=${encodeURIComponent(q)}`)
            if (!res.ok) throw new Error()
            setResults(await res.json())
            setSearched(true)
        } catch {
            setError('Не удалось связаться с сервером. Запущен ли бэкенд?')
        }
    }

    return (
        <div>
            <h1>Проверка новостройки</h1>
            <p className="sub">Введите название ЖК, чтобы узнать риск перед покупкой</p>

            <form onSubmit={search} className="row">
                <input
                    value={q}
                    onChange={e => setQ(e.target.value)}
                    placeholder="Например: ЖК Речной"
                />
                <button type="submit">Проверить</button>
            </form>

            {error && <p className="err">{error}</p>}
            {searched && results.length === 0 && <p>Ничего не найдено.</p>}

            <ul className="list">
                {results.map(c => (
                    <li key={c.id} onClick={() => navigate(`/report/${c.id}`)}>
                        <b>{c.name}</b>
                        <span>{c.developer?.name}</span>
                    </li>
                ))}
            </ul>
        </div>
    )
}