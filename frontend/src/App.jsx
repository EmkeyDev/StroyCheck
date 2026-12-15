import { Routes, Route, useParams } from 'react-router-dom'
import Home from './Home.jsx'
import Report from './Report.jsx'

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
            </Routes>
        </div>
    )
}