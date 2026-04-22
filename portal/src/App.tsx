import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import { AuthProvider, useAuth } from './context/AuthContext'
import Layout from './components/Layout'
import LoginPage from './pages/LoginPage'
import DashboardPage from './pages/DashboardPage'
import JobsPage from './pages/JobsPage'
import JobDetailPage from './pages/JobDetailPage'
import SubmitJobPage from './pages/SubmitJobPage'
import DlqPage from './pages/DlqPage'
import ApiKeysPage from './pages/ApiKeysPage'
import AdminPage from './pages/AdminPage'
import MetricsPage from './pages/MetricsPage'

function ProtectedRoutes() {
  const { isAuthenticated } = useAuth()
  if (!isAuthenticated) return <Navigate to="/login" replace />
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<DashboardPage />} />
        <Route path="jobs" element={<JobsPage />} />
        <Route path="jobs/new" element={<SubmitJobPage />} />
        <Route path="jobs/:id" element={<JobDetailPage />} />
        <Route path="dlq" element={<DlqPage />} />
        <Route path="api-keys" element={<ApiKeysPage />} />
        <Route path="admin" element={<AdminPage />} />
        <Route path="metrics" element={<MetricsPage />} />
      </Route>
    </Routes>
  )
}

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/*" element={<ProtectedRoutes />} />
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  )
}
