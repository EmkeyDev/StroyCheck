import { Routes, Route, useParams } from 'react-router-dom'
import Home from './Home.jsx'
import Report from './Report.jsx'
import Admin from './Admin.jsx'

function ReportRoute() {
    const { id } = useParams()
    return <Report key={id} />
}

export default function App() {
    return (
        <div className="wrap">
            <Routes>
                <Route path="/" element={<Home />} />
                <Route path="/report/:id" element={<ReportRoute />} />
                <Route path="/admin" element={<Admin />} />
            </Routes>
        </div>
    )
}