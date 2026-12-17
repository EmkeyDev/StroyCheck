import { Routes, Route, useParams, useLocation, Link } from 'react-router-dom'
import Home from './Home.jsx'
import Report from './Report.jsx'
import Admin from './Admin.jsx'

function ReportRoute() {
    const { id } = useParams()
    return <Report key={id} />
}

const NAV = [
    { hash: 'map', label: 'Карта' },
    { hash: 'method', label: 'Как мы считаем' },
    { hash: 'ranking', label: 'Рейтинг' },
]

function Header() {
    const { pathname } = useLocation()
    const onHome = pathname === '/'

    return (
        <header className="sc-nav">
            <Link to="/" className="sc-brand">
                <b>Проверка ЖК</b>
                <span>Бишкек · риски застройщиков</span>
            </Link>

            <nav className="sc-nav-links">
                {NAV.map(n =>
                    onHome
                        ? <a key={n.hash} href={`#${n.hash}`}>{n.label}</a>
                        : <Link key={n.hash} to="/">{n.label}</Link>
                )}
                <Link to="/admin" className="sc-nav-cta">Модерация</Link>
            </nav>
        </header>
    )
}

export default function App() {
    return (
        <div className="wrap">
            <Header />
            <Routes>
                <Route path="/" element={<Home />} />
                <Route path="/report/:id" element={<ReportRoute />} />
                <Route path="/admin" element={<Admin />} />
            </Routes>
        </div>
    )
}
