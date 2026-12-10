import { createContext, useCallback, useContext, useState } from 'react'

const MaintenanceContext = createContext(null)

export function MaintenanceProvider({ children }) {
  const [visible, setVisible] = useState(false)
  const reportOutage = useCallback(() => setVisible(true), [])

  return (
    <MaintenanceContext.Provider value={{ reportOutage }}>
      {children}
      {visible ? <MaintenanceNotice /> : null}
    </MaintenanceContext.Provider>
  )
}

export function useMaintenance() {
  const context = useContext(MaintenanceContext)
  if (!context) {
    throw new Error('useMaintenance must be used within MaintenanceProvider')
  }
  return context
}

function MaintenanceNotice() {
  return (
    <div className="maintenance-notice" role="status">
      <span className="maintenance-mark" aria-hidden="true">
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none">
          <path d="M12 3.4 2.9 20.1h18.2L12 3.4Z" stroke="currentColor" strokeWidth="1.8" strokeLinejoin="round" />
          <path d="M12 9.2v5" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
          <circle cx="12" cy="17.1" r="0.95" fill="currentColor" />
        </svg>
      </span>
      <p>Ведутся технические работы</p>
    </div>
  )
}
