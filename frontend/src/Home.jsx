import {useEffect, useMemo, useRef, useState} from 'react'
import {Link, useNavigate} from 'react-router-dom'
import * as maplibregl from 'maplibre-gl'
import Map, {Marker, NavigationControl} from 'react-map-gl/maplibre'
import 'maplibre-gl/dist/maplibre-gl.css'


const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080/api').replace(/\/+$/, '')

// const TILE_HOST = 'tile.openstreetmap.org'

// const MAP_STYLE = {
//     version: 8,
//     sources: {
//         osm: {
//             type: 'raster',
//             tiles: [`https://${TILE_HOST}/{z}/{x}/{y}.png`],
//             tileSize: 256,
//             attribution: '&copy; OpenStreetMap',
//         },
//     },
//     layers: [
//         {
//             id: 'osm',
//             type: 'raster',
//             source: 'osm',
//             paint: {
//                 'raster-saturation': -0.35,
//                 'raster-brightness-min': 0.05,
//             },
//         },
//     ],
// }
const MAP_STYLE = ['https:/', 'tiles.openfreemap.org', 'styles', 'liberty'].join('/')


const LEVELS = {
    LOW: {label: 'Низкий риск', short: 'Низкий', color: '#147d52', badgeClass: 'risk-badge low'},
    MEDIUM: {label: 'Средний риск', short: 'Средний', color: '#b87b0e', badgeClass: 'risk-badge medium'},
    HIGH: {label: 'Высокий риск', short: 'Высокий', color: '#c93b3b', badgeClass: 'risk-badge high'},
}

const FILTERS = [
    {key: 'ALL', label: 'Все объекты'},
    {key: 'LOW', label: 'Зелёный'},
    {key: 'MEDIUM', label: 'Жёлтый'},
    {key: 'HIGH', label: 'Красный'},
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

export default function Home() {
    const [items, setItems] = useState([])
    const [q, setQ] = useState('')
    const [filter, setFilter] = useState('ALL')
    const [error, setError] = useState('')
    const [selectedId, setSelectedId] = useState(null)
    const [mapCardId, setMapCardId] = useState(null)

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

    const [zoom, setZoom] = useState(12.2)


    return (
        <div className="sc-page">
            <div className="sc-hero">
                <div>
                    <div className="sc-eyebrow">Недвижимость · проверка рисков</div>
                    <h1>Выбирайте квартиру<br/>с пониманием рисков</h1>
                    <p className="sub">Найдите ЖК по названию или адресу и узнайте риск перед покупкой</p>
                </div>
                <div className="sc-hero-side">
                    <div className="sc-note">
                        Реестры Минстроя / Госстроя КР, публикации СМИ и открытые сводки по Бишкеку.
                    </div>
                    <Link to="/admin" className="sc-admin-link">
                        Модерация новостей →
                    </Link>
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

            <div className="sc-workspace">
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
                                            onClick={e => {
                                                e.originalEvent.stopPropagation()
                                                handleSelectMarker(c, lat, lng)
                                            }}
                                        >
                                            <div
                                                className={`sc-pin ${isActive ? 'active' : ''}`}
                                                style={isActive ? {backgroundColor: levelMeta.color} : undefined}
                                            >
    <span
        className="sc-pin-dot"
        style={{backgroundColor: isActive ? '#ffffff' : levelMeta.color}}
    />
                                                <span className="sc-pin-label">{c.name}</span>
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
                            <p>Нажмите на карточку для перехода к отчёту</p>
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
        </div>
    )
}