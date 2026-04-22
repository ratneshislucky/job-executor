import React, { createContext, useContext, useState, useCallback } from 'react'

interface AuthContextValue {
  apiKey: string | null
  login: (apiKey: string) => void
  logout: () => void
  isAuthenticated: boolean
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [apiKey, setApiKey] = useState<string | null>(() => localStorage.getItem('apiKey'))

  const login = useCallback((key: string) => {
    localStorage.setItem('apiKey', key)
    setApiKey(key)
  }, [])

  const logout = useCallback(() => {
    localStorage.removeItem('apiKey')
    setApiKey(null)
  }, [])

  return (
    <AuthContext.Provider value={{ apiKey, login, logout, isAuthenticated: !!apiKey }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used within AuthProvider')
  return ctx
}
