import { Route, Routes } from 'react-router'
import { Layout } from './components/Layout'
import { MessageProvider } from './messages'
import { CustomerPage } from './pages/CustomerPage'
import { CustomersPage } from './pages/CustomersPage'
import { LoginPage } from './pages/LoginPage'
import { NotFoundPage } from './pages/NotFoundPage'
import { UploadPage } from './pages/UploadPage'
import { SessionProvider } from './session'

export function App() {
  return (
    <SessionProvider>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        {/* Layout sends visitors without a login to /login. The backend checks every call as well.
            The messages are inside, so that they disappear with a logout */}
        <Route element={<MessageProvider><Layout /></MessageProvider>}>
          <Route path="/" element={<CustomersPage />} />
          <Route path="/customers/:id" element={<CustomerPage />} />
          <Route path="/upload" element={<UploadPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Routes>
    </SessionProvider>
  )
}
