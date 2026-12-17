import {useEffect, useMemo, useRef, useState} from 'react'
import {Link, useNavigate} from 'react-router-dom'
import * as maplibregl from 'maplibre-gl'
import workerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?url'
import Map, {Marker, NavigationControl} from 'react-map-gl/maplibre'
import 'maplibre-gl/dist/maplibre-gl.css'

maplibregl.setWorkerUrl(workerUrl)


const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080/api').replace(/\/+$/, '')

// Светлая нейтральная подложка — ложится в тёплую гамму сайта (см. фильтр в index.css)
// const MAP_STYLE = ['https:/', 'tiles.openfreemap.org', 'styles', 'positron'].join('/')
const MAP_STYLE = ['https:/', 'tiles.openfreemap.org', 'styles', 'liberty'].join('/')

// color    — приглушённый, для интерфейса (список, бейджи)
// mapColor — яркий, только для меток на карте
const LEVELS = {
    LOW: {label: 'Низкий риск', short: 'Низкий', color: '#4f7f6a', mapColor: '#1f9d57', badgeClass: 'risk-badge low', tone: 'low'},
    MEDIUM: {label: 'Средний риск', short: 'Средний', color: '#a8832d', mapColor: '#f2a900', badgeClass: 'risk-badge medium', tone: 'medium'},
    HIGH: {label: 'Высокий риск', short: 'Высокий', color: '#a8443f', mapColor: '#e03131', badgeClass: 'risk-badge high', tone: 'high'},
}

const FILTERS = [
    {key: 'ALL', label: 'Все объекты'},
    {key: 'LOW', label: 'Низкий'},
    {key: 'MEDIUM', label: 'Средний'},
    {key: 'HIGH', label: 'Высокий'},
]

const STEPS = [
    {
        title: 'Сбор данных',
        text: 'Реестры Минстроя и Госстроя КР, публикации СМИ и открытые сводки по Бишкеку.',
    },
    {
        title: 'Выявление признаков риска',
        text: 'Каждое замечание из источников фиксируется как отдельная причина со своим весом.',
    },
    {
        title: 'Итоговый балл',
        text: 'Веса суммируются: чем выше балл, тем выше риск. По баллу объекту присваивается уровень.',
    },
    {
        title: 'Пояснение и вопросы',
        text: 'Оценка объясняется простым языком, а к каждой причине готовится вопрос для менеджера застройщика.',
    },
]

const LEGEND = [
    {tone: 'low', label: 'Низкий риск', text: 'В доступных источниках существенных замечаний не найдено.'},
    {tone: 'medium', label: 'Средний риск', text: 'Есть отдельные замечания — стоит уточнить детали у застройщика.'},
    {tone: 'high', label: 'Высокий риск', text: 'Найдены серьёзные или многочисленные замечания. Требуется проверка документов.'},
]

const FALLBACK_COORDS = [
    [42.8746, 74.6057],
    [42.8427, 74.6143],
    [42.8712, 74.5968],
    [42.8415, 74.5734],
    [42.8669, 74.6218],
    [42.8515, 74.6612],
]

function getCoords(item, index) {
    const lat = Number(item.lat ?? item.latitude)
    const lng = Number(item.lng ?? item.lon ?? item.longitude)
    if (!Number.isNaN(lat) && !Number.isNaN(lng) && lat !== 0 && lng !== 0) {
        return [lat, lng]
    }
    return FALLBACK_COORDS[index % FALLBACK_COORDS.length]
}

function RankList({title, tone, rows, onOpen, empty}) {
    return (
        <div>
            <div className="sc-rank-title">
                <span className={`sc-dot ${tone}`}/>
                {title}
            </div>
            {rows.length === 0 && <div className="sc-empty-dark">{empty}</div>}
            <ul className="sc-rank-list">
                {rows.map((c, i) => {
                    const lvl = LEVELS[c.level] || LEVELS.LOW
                    return (
                        <li key={c.id} className="sc-rank-item" onClick={() => onOpen(c.id)}>
                            <span className="sc-rank-n">{String(i + 1).padStart(2, '0')}</span>
                            <div>
                                <b>{c.name}</b>
                                <span className="addr">{c.address || 'Адрес уточняется'}</span>
                            </div>
                            <span className={`sc-rank-score ${lvl.tone}`}>{c.score ?? '—'}</span>
                        </li>
                    )
                })}
            </ul>
        </div>
    )
}

export default function Home() {
    const [items, setItems] = useState([])
    const [q, setQ] = useState('')
    const [filter, setFilter] = useState('ALL')
    const [error, setError] = useState('')
    const [selectedId, setSelectedId] = useState(null)
    const [mapCardId, setMapCardId] = useState(null)
    const [zoom, setZoom] = useState(12.2)

    const navigate = useNavigate()
    const mapRef = useRef(null)

    useEffect(() => {
        fetch(`${API}/complexes`)
            .then(r => {
                if (!r.ok) throw new Error()
                return r.json()
            })
            .then(setItems)
            .catch(() => setError('Не удалось связаться с сервером. Запущен ли бэкенд?'))
    }, [])

    const text = q.trim().toLowerCase()
    const shown = useMemo(() => {
        return items
            .filter(c => filter === 'ALL' || c.level === filter)
            .filter(c => !text || `${c.name} ${c.address ?? ''}`.toLowerCase().includes(text))
            .sort((a, b) => (b.score ?? 0) - (a.score ?? 0))
    }, [items, filter, text])

    // Сводка по всей базе (не зависит от поиска и фильтров)
    const stats = useMemo(() => {
        const count = lvl => items.filter(c => c.level === lvl).length
        return {total: items.length, low: count('LOW'), medium: count('MEDIUM'), high: count('HIGH')}
    }, [items])

    const riskiest = useMemo(
        () => [...items].filter(c => c.level === 'HIGH' || c.level === 'MEDIUM')
            .sort((a, b) => (b.score ?? 0) - (a.score ?? 0)).slice(0, 5),
        [items]
    )
    const safest = useMemo(
        () => [...items].filter(c => c.level === 'LOW')
            .sort((a, b) => (a.score ?? 0) - (b.score ?? 0)).slice(0, 5),
        [items]
    )

    const activeMapProperty = useMemo(
        () => shown.find(c => c.id === mapCardId) || null,
        [shown, mapCardId]
    )

    const handleSelectMarker = (complex, lat, lng) => {
        setMapCardId(complex.id)
        setSelectedId(complex.id)
        mapRef.current?.flyTo({
            center: [lng, lat],
            zoom: 14.5,
            duration: 800,
        })
    }

    const mapRisk = activeMapProperty ? (LEVELS[activeMapProperty.level] || LEVELS.LOW) : null
    const val = n => (items.length ? n : '—')

    return (
        <div className="sc-page">
            <div className="sc-hero">
                <div>
                    <div className="sc-eyebrow">Недвижимость · проверка рисков</div>
                    <h1>Выбирайте квартиру<br/>с пониманием рисков</h1>
                    <p className="sub">Найдите ЖК по названию или адресу и узнайте риск перед покупкой.</p>
                </div>
                <div className="sc-hero-side">
                    <div className="sc-note">
                        Реестры Минстроя / Госстроя КР, публикации СМИ и открытые сводки по Бишкеку.
                    </div>
                    <Link to="/admin" className="sc-admin-link">Модерация новостей →</Link>
                </div>
            </div>

            <div className="sc-stats">
                <div className="sc-stat">
                    <div className="sc-stat-num">{val(stats.total)}</div>
                    <div className="sc-stat-label">Объектов в базе</div>
                </div>
                <div className="sc-stat">
                    <div className="sc-stat-num"><span className="sc-dot low"/>{val(stats.low)}</div>
                    <div className="sc-stat-label">Низкий риск</div>
                </div>
                <div className="sc-stat">
                    <div className="sc-stat-num"><span className="sc-dot medium"/>{val(stats.medium)}</div>
                    <div className="sc-stat-label">Средний риск</div>
                </div>
                <div className="sc-stat">
                    <div className="sc-stat-num"><span className="sc-dot high"/>{val(stats.high)}</div>
                    <div className="sc-stat-label">Высокий риск</div>
                </div>
            </div>

            <div className="sc-toolbar">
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
                            type="button"
                            className={filter === f.key ? 'chip active' : 'chip'}
                            onClick={() => setFilter(f.key)}
                        >
                            {f.label}
                        </button>
                    ))}
                </div>
            </div>

            {error && <p className="err">{error}</p>}

            <div className="sc-workspace" id="map">
                <section className="sc-panel">
                    <div className="sc-panel-head">
                        <div>
                            <h2>Карта жилых комплексов</h2>
                            <p>Нажмите на метку, чтобы открыть краткую карточку</p>
                        </div>
                        <span className="sc-tag">Бишкек</span>
                    </div>

                    <div className="sc-map-wrap">
                        <div className={`sc-map ${zoom < 13.4 ? 'zoom-far' : ''}`} style={{overflow: 'hidden'}}>
                            <Map
                                ref={mapRef}
                                mapLib={maplibregl}
                                initialViewState={{
                                    longitude: 74.6057,
                                    latitude: 42.8746,
                                    zoom: 12.2,
                                    pitch: 25,
                                }}
                                scrollZoom={false}
                                mapStyle={MAP_STYLE}
                                style={{width: '100%', height: '100%'}}
                                onZoom={e => setZoom(e.viewState.zoom)}
                            >
                                <NavigationControl position="top-right" showCompass={false}/>

                                {shown.map((c, idx) => {
                                    const levelMeta = LEVELS[c.level] || LEVELS.LOW
                                    const [lat, lng] = getCoords(c, idx)
                                    const isActive = selectedId === c.id

                                    return (
                                        <Marker
                                            key={c.id}
                                            longitude={lng}
                                            latitude={lat}
                                            anchor="bottom"
                                            style={{zIndex: isActive ? 1000 : Math.round(c.score ?? 0)}}
                                            onClick={e => {
                                                e.originalEvent.stopPropagation()
                                                handleSelectMarker(c, lat, lng)
                                            }}
                                        >
                                            <div
                                                className={`sc-marker ${isActive ? 'active' : ''}`}
                                                style={{
                                                    '--c': levelMeta.mapColor,
                                                    '--t': c.level === 'MEDIUM' ? '#1d242b' : '#fff',
                                                }}
                                            >
                                                <span className="sc-marker-body">{c.score ?? '•'}</span>
                                                <span className="sc-marker-label">{c.name}</span>
                                            </div>
                                        </Marker>
                                    )
                                })}
                            </Map>
                        </div>

                        {activeMapProperty && mapRisk && (
                            <div className="map-card open" role="region" aria-label="Карточка объекта на карте">
                                <div className="map-card-top">
                                    <span className={mapRisk.badgeClass}>● {mapRisk.label}</span>
                                    <button
                                        type="button"
                                        className="map-card-close"
                                        onClick={() => setMapCardId(null)}
                                        aria-label="Закрыть карточку"
                                    >
                                        ×
                                    </button>
                                </div>
                                <div className="map-card-title">{activeMapProperty.name}</div>
                                <div className="map-card-sub">
                                    {activeMapProperty.address || 'Адрес уточняется'}
                                </div>
                                <div className="map-card-actions">
                                    <button
                                        type="button"
                                        className="map-card-btn"
                                        onClick={() => navigate(`/report/${activeMapProperty.id}`)}
                                    >
                                        Подробнее →
                                    </button>
                                </div>
                            </div>
                        )}
                    </div>
                </section>

                <section className="sc-panel sc-list-panel">
                    <div className="sc-panel-head">
                        <div>
                            <h2>Список объектов</h2>
                            <p>Нажмите на строку для перехода к отчёту</p>
                        </div>
                        <span className="sc-tag">Найдено: {shown.length}</span>
                    </div>

                    <ul className="list">
                        {shown.map(c => {
                            const levelMeta = LEVELS[c.level] || LEVELS.LOW
                            return (
                                <li
                                    key={c.id}
                                    className={selectedId === c.id ? 'selected' : ''}
                                    onClick={() => navigate(`/report/${c.id}`)}
                                >
                                    <div className="info">
                                        <b>{c.name}</b>
                                        <span>{c.address}</span>
                                    </div>
                                    <div className="pill" style={{background: levelMeta.color}}>
                                        {levelMeta.short}
                                    </div>
                                </li>
                            )
                        })}
                    </ul>
                </section>
            </div>

            <section className="sc-section" id="method">
                <div className="sc-section-head">
                    <div className="sc-eyebrow">Методика</div>
                    <h2>От открытых данных — к понятной оценке</h2>
                    <p>Мы не выносим вердиктов: показываем, на чём основана оценка, и подсказываем, что уточнить перед покупкой.</p>
                </div>

                <div className="sc-method">
                    <ol className="sc-steps">
                        {STEPS.map((s, i) => (
                            <li key={s.title} className="sc-step">
                                <span className="sc-step-num">{String(i + 1).padStart(2, '0')}</span>
                                <div>
                                    <h3>{s.title}</h3>
                                    <p>{s.text}</p>
                                </div>
                            </li>
                        ))}
                    </ol>

                    <aside className="sc-legend">
                        <div className="sc-legend-head">Что означают цвета</div>
                        {LEGEND.map(l => (
                            <div key={l.tone} className="sc-legend-row">
                                <span className={`risk-badge ${l.tone}`}>● {l.label}</span>
                                <p>{l.text}</p>
                            </div>
                        ))}
                    </aside>
                </div>
            </section>

            <section className="sc-dark" id="ranking">
                <div className="sc-section-head">
                    <div className="sc-eyebrow">Рейтинг</div>
                    <h2>Где риск выше, а где — ниже</h2>
                    <p>Чем выше балл, тем больше замечаний найдено в открытых источниках.</p>
                </div>

                <div className="sc-ranks">
                    <RankList
                        title="Требуют внимания"
                        tone="high"
                        rows={riskiest}
                        onOpen={id => navigate(`/report/${id}`)}
                        empty="Объектов со средним и высоким риском пока нет."
                    />
                    <RankList
                        title="Наименьший риск"
                        tone="low"
                        rows={safest}
                        onOpen={id => navigate(`/report/${id}`)}
                        empty="Объектов с низким риском пока нет."
                    />
                </div>
            </section>

            <footer className="sc-footer">
                <p>
                    Оценка основана на данных из открытых источников и носит информационный характер.
                    Это не юридическое заключение.
                </p>
                <Link to="/admin">Модерация новостей →</Link>
            </footer>
        </div>
    )
}
