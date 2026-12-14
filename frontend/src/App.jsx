import { Routes, Route } from 'react-router-dom'
import Home from './Home.jsx'
import Report from './Report.jsx'

export default function App() {
  return (
      <div className="wrap">
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/report/:id" element={<Report />} />
        </Routes>
      </div>
  )
}