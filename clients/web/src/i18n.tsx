import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'

export type Language = 'en' | 'es'

// The English text is the key. Texts that come from the services are shown as received.
const spanish: Record<string, string> = {
  'Track medical referrals with confidence': 'Seguimiento confiable de derivaciones médicas',
  'Administrative follow-up of traumatology referrals.':
    'Seguimiento administrativo de derivaciones de traumatología.',
  'Sign in': 'Iniciar sesión',
  'Create patient account': 'Crear cuenta de paciente',
  'Secure sign-in': 'Inicio de sesión seguro',
  'Your account is checked against the hospital directory.':
    'Tu cuenta se valida contra el directorio del hospital.',
  'Verified patient accounts': 'Cuentas de paciente verificadas',
  'Patients confirm their email before they can sign in.':
    'Los pacientes confirman su correo antes de iniciar sesión.',
  'Notification inbox': 'Bandeja de notificaciones',
  'Your notices in one place, newest first.': 'Tus avisos en un solo lugar, los más recientes primero.',
  'Welcome back. Enter your credentials.': 'Bienvenido de nuevo. Ingresa tus credenciales.',
  'Sign in with your MediTrack account.': 'Inicia sesión con tu cuenta de MediTrack.',
  'Register as a patient to access MediTrack.': 'Regístrate como paciente para acceder a MediTrack.',
  Username: 'Usuario',
  'Given name': 'Nombre',
  Surname: 'Apellido',
  'Use letters, spaces, apostrophes or hyphens only': 'Usa solo letras, espacios, apóstrofos o guiones',
  Menu: 'Menú',
  'Close menu': 'Cerrar menú',
  Close: 'Cerrar',
  'Main navigation': 'Navegación principal',
  '{count} unread': '{count} sin leer',
  'All read': 'Todo leído',
  Notifications: 'Notificaciones',
  Password: 'Contraseña',
  Show: 'Mostrar',
  Hide: 'Ocultar',
  'Show password': 'Mostrar contraseña',
  'Hide password': 'Ocultar contraseña',
  'This field is required': 'Este campo es obligatorio',
  'New patient? Create an account': '¿Primera vez como paciente? Crea una cuenta',
  'If you just registered, open the link in your email first.':
    'Si acabas de registrarte, primero abre el enlace que llegó a tu correo.',
  'Invalid credentials': 'Credenciales incorrectas',
  'The service is temporarily unavailable. Please try again in a few minutes.':
    'El servicio no está disponible por el momento. Inténtalo en unos minutos.',
  "We can't reach MediTrack. Check your connection and try again.":
    'No podemos conectar con MediTrack. Revisa tu conexión e inténtalo de nuevo.',
  'Your session expired. Sign in again.': 'Tu sesión expiró. Inicia sesión de nuevo.',
  'Signing in...': 'Iniciando sesión...',
  Email: 'Correo electrónico',
  'Confirm password': 'Confirmar contraseña',
  "3 to 20 characters: letters, digits, '.', '_' or '-', starting with a letter. Saved in lowercase.":
    "De 3 a 20 caracteres: letras, números, '.', '_' o '-', comenzando con una letra. Se guarda en minúsculas.",
  'Password requirements': 'Requisitos de la contraseña',
  '8 to 128 characters': 'De 8 a 128 caracteres',
  'At least three of: uppercase, lowercase, number, symbol':
    'Al menos tres de: mayúscula, minúscula, número, símbolo',
  'Does not contain your username': 'No contiene tu nombre de usuario',
  'Create account': 'Crear cuenta',
  'Creating account...': 'Creando cuenta...',
  'Already have an account? Sign in': '¿Ya tienes cuenta? Inicia sesión',
  'The username does not have the required format': 'El usuario no tiene el formato requerido',
  'Enter a valid email address': 'Ingresa un correo válido',
  'Passwords do not match': 'Las contraseñas no coinciden',
  'Username not available': 'Nombre de usuario no disponible',
  'The password does not meet the password policy':
    'La contraseña no cumple la política de contraseñas',
  'Check your email': 'Revisa tu correo',
  'We sent a verification link to {email}. It works once and expires in 24 hours.':
    'Enviamos un enlace de verificación a {email}. Funciona una sola vez y caduca en 24 horas.',
  'Go to sign in': 'Ir a iniciar sesión',
  Inbox: 'Bandeja de entrada',
  'Sign out': 'Cerrar sesión',
  'Sign out?': '¿Cerrar sesión?',
  'You will need to sign in again.': 'Tendrás que iniciar sesión de nuevo.',
  Cancel: 'Cancelar',
  Back: 'Volver',
  'Load more': 'Cargar más',
  'Loading...': 'Cargando...',
  'You have no notifications yet': 'Aún no tienes notificaciones',
  'We could not load your notifications.': 'No pudimos cargar tus notificaciones.',
  'Try again': 'Reintentar',
  'Select a notification': 'Selecciona una notificación',
  'Choose an item from your inbox to read its full message.':
    'Elige un elemento de tu bandeja para leer el mensaje completo.',
  Unread: 'No leída',
  Language: 'Idioma',
  PATIENT: 'Paciente',
  ORIGINATING_PHYSICIAN: 'Médico de origen',
  ORIGINATING_COORDINATOR: 'Coordinador de origen',
  RECEIVING_COORDINATOR: 'Coordinador receptor',
  SUPERVISOR: 'Supervisor',
  ADMIN: 'Administrador',
  Referrals: 'Derivaciones',
  Facilities: 'Centros de salud',
  Facility: 'Centro',
  'Search facilities': 'Buscar centros',
  'Name or id': 'Nombre o identificador',
  Network: 'Red',
  'All networks': 'Todas las redes',
  Traumatology: 'Traumatología',
  'No traumatology': 'Sin traumatología',
  'Care level': 'Nivel de atención',
  Any: 'Cualquiera',
  Yes: 'Sí',
  No: 'No',
  '1 facility': '1 centro',
  '{count} facilities': '{count} centros',
  'No facility matches your search': 'Ningún centro coincide con tu búsqueda',
  'There are no facilities yet': 'Aún no hay centros',
  'We could not load the facilities.': 'No pudimos cargar los centros.',
  'Select a facility': 'Selecciona un centro',
  'Choose a facility from the list to see its details.': 'Elige un centro de la lista para ver su detalle.',
  ACTIVE: 'Activo',
  INACTIVE: 'Inactivo',
  PRIMARY: 'Primario',
  SECONDARY: 'Secundario',
  TERTIARY: 'Terciario',
  'New facility': 'Nuevo centro',
  'Edit facility': 'Editar centro',
  Edit: 'Editar',
  Activate: 'Activar',
  Deactivate: 'Desactivar',
  'Activate {name}?': '¿Activar {name}?',
  'Deactivate {name}?': '¿Desactivar {name}?',
  'It leaves the list of active facilities and is no longer offered as a destination of new referrals. Old referrals keep showing its name.':
    'Sale de la lista de centros activos y ya no se ofrece como destino de nuevas derivaciones. Las derivaciones anteriores siguen mostrando su nombre.',
  'It returns to the list of active facilities and can be chosen again as a destination.':
    'Vuelve a la lista de centros activos y se puede elegir otra vez como destino.',
  'Only the administrator changes the catalog.': 'Solo el administrador cambia el catálogo.',
  'Facility id': 'Identificador del centro',
  'The id never changes.': 'El identificador no cambia nunca.',
  'Lowercase letters, digits and hyphens, for example clinic-e. It cannot be changed later.':
    'Minúsculas, dígitos y guiones, por ejemplo clinic-e. No se puede cambiar después.',
  Name: 'Nombre',
  'Facilities with the same network are in the same network, for example network-north.':
    'Los centros con la misma red pertenecen a la misma red, por ejemplo network-north.',
  'Choose a level': 'Elige un nivel',
  'Only facilities with traumatology can receive referrals.':
    'Solo los centros con traumatología pueden recibir derivaciones.',
  'Choose an option': 'Elige una opción',
  'Save changes': 'Guardar cambios',
  'Create facility': 'Crear centro',
  'Nothing changed.': 'No cambiaste ningún dato.',
  Referral: 'Derivación',
  'My referrals': 'Mis derivaciones',
  'Referrals of my facility': 'Derivaciones de mi centro',
  'Incoming referrals': 'Derivaciones recibidas',
  'New referral': 'Nueva derivación',
  'Search referrals': 'Buscar derivaciones',
  'Referral, patient, facility or text': 'Derivación, paciente, centro o texto',
  Status: 'Estado',
  'All statuses': 'Todos los estados',
  From: 'Desde',
  To: 'Hasta',
  '{count} referrals': '{count} derivaciones',
  'No referral matches your search': 'Ninguna derivación coincide con tu búsqueda',
  'There are no referrals yet': 'Aún no hay derivaciones',
  'We could not load the referrals.': 'No pudimos cargar las derivaciones.',
  'We could not load the referral.': 'No pudimos cargar la derivación.',
  'Select a referral': 'Selecciona una derivación',
  'Choose a referral from the list to see its details and its timeline.':
    'Elige una derivación de la lista para ver su detalle y su historial.',
  'Version {version}': 'Versión {version}',
  Patient: 'Paciente',
  Origin: 'Origen',
  Destination: 'Destino',
  'Authorization code': 'Código de autorización',
  'Authorization code (optional)': 'Código de autorización (opcional)',
  Sent: 'Enviada',
  'Last change': 'Último cambio',
  'Receipt due': 'Recepción antes de',
  Summary: 'Resumen',
  Timeline: 'Historial',
  Reason: 'Motivo',
  'Saving...': 'Guardando...',
  'Confirm receipt': 'Confirmar recepción',
  Accept: 'Aceptar',
  'Return for correction': 'Devolver para corrección',
  'Correct and resubmit': 'Corregir y reenviar',
  'Close referral': 'Cerrar derivación',
  'Return referral': 'Devolver derivación',
  'Resubmit referral': 'Reenviar derivación',
  'Send referral': 'Enviar derivación',
  'What must the origin correct?': '¿Qué debe corregir el origen?',
  'Up to 500 characters. Staff of both facilities read it; the patient does not.':
    'Hasta 500 caracteres. El personal de ambos centros lo lee; el paciente no.',
  'Up to 500 characters. Do not write clinical records.':
    'Hasta 500 caracteres. No escribas historia clínica.',
  'Needed when the destination is in another network. 6 to 20 capital letters, digits or hyphens.':
    'Se necesita cuando el destino está en otra red. De 6 a 20 mayúsculas, números o guiones.',
  'The destination is in another network: its authorization is required.':
    'El destino está en otra red: su autorización es obligatoria.',
  'Patient code': 'Código del paciente',
  'Synthetic code, for example PAT-SYN-0001': 'Código sintético, por ejemplo PAT-SYN-0001',
  'Only active facilities with traumatology': 'Solo centros activos con traumatología',
  'Choose a facility': 'Elige un centro',
  'From {facility}': 'Desde {facility}',
  'We could not load the facilities. Try again in a few minutes.':
    'No pudimos cargar los centros. Inténtalo en unos minutos.',
  'Use the synthetic code, for example PAT-SYN-0001': 'Usa el código sintético, por ejemplo PAT-SYN-0001',
  'Use 6 to 20 capital letters, digits or hyphens': 'Usa de 6 a 20 mayúsculas, números o guiones',
  'Use at most 500 characters': 'Usa como máximo 500 caracteres',
  'Check the data and try again.': 'Revisa los datos e inténtalo de nuevo.',
  'You are not allowed to do this.': 'No tienes permiso para hacer esto.',
  'The referral was not found.': 'No se encontró la derivación.',
  'The facility was not found.': 'No se encontró el centro.',
  'A facility with that id already exists.': 'Ya existe un centro con ese identificador.',
  'Use 3 to 40 characters': 'Usa de 3 a 40 caracteres',
  'Use lowercase letters, digits and hyphens, for example hospital-b':
    'Usa minúsculas, dígitos y guiones, por ejemplo hospital-b',
  'Use at most 120 characters': 'Usa como máximo 120 caracteres',
  'Use at most 40 characters': 'Usa como máximo 40 caracteres',
  'The referral changed in the meantime. Open it again to see its current state.':
    'La derivación cambió mientras tanto. Ábrela de nuevo para ver su estado actual.',
  'Something went wrong. Please try again.': 'Algo salió mal. Inténtalo de nuevo.',
  SUBMITTED: 'Enviada',
  RECEIVED: 'Recibida',
  ACCEPTED: 'Aceptada',
  RETURNED: 'Devuelta',
  RESUBMITTED: 'Reenviada',
  CLOSED: 'Cerrada',
  INTERNAL: 'Interna',
  EXTERNAL: 'Externa',
  'My profile': 'Mi perfil',
  'Patient registry': 'Registro de pacientes',
  'National ID': 'Cédula',
  'Birth date': 'Fecha de nacimiento',
  Sex: 'Sexo',
  Phone: 'Teléfono',
  Address: 'Dirección',
  'Home facility': 'Centro de salud habitual',
  'Not registered': 'No registrado',
  'If something is wrong, ask the coordinator of your health center to correct it.':
    'Si algo está mal, pide al coordinador de tu centro de salud que lo corrija.',
  'We could not load your profile.': 'No pudimos cargar tu perfil.',
  'Your profile is not in the patient registry yet.': 'Tu perfil aún no está en el registro de pacientes.',
  '10 digits, without hyphens': '10 dígitos, sin guiones',
  'Enter the 10 digits of your identity card': 'Ingresa los 10 dígitos de tu cédula',
  'This identity card is already registered': 'Esta cédula ya está registrada',
  'Enter a valid birth date': 'Ingresa una fecha de nacimiento válida',
  'Which health center do you attend?': '¿En qué centro de salud te atiendes?',
  'Choose a health center': 'Elige un centro de salud',
  'We could not load the health centers. Please try again in a few minutes.':
    'No pudimos cargar los centros de salud. Inténtalo de nuevo en unos minutos.',
  FEMALE: 'Femenino',
  MALE: 'Masculino',
  'Audit trail': 'Auditoría',
  'Enter a referral id or a correlation id to see who did what and when.':
    'Ingresa el id de una derivación o un id de correlación para ver quién hizo qué y cuándo.',
  'Search by': 'Buscar por',
  'Referral id': 'Id de la derivación',
  'Correlation id': 'Id de correlación',
  Search: 'Buscar',
  'Use 1 to 64 letters, digits or hyphens': 'Usa de 1 a 64 letras, dígitos o guiones',
  'No audit records for this search.': 'No hay registros de auditoría para esta búsqueda.',
  '{count} records, oldest first': '{count} registros, del más antiguo al más reciente',
  Time: 'Fecha y hora',
  Action: 'Acción',
  Actor: 'Actor',
  Role: 'Rol',
  'We could not load the audit trail.': 'No pudimos cargar la auditoría.',
  AUDITOR: 'Auditor',
  SYSTEM: 'Sistema',
  REFERRAL_SUBMITTED: 'Derivación enviada',
  REFERRAL_RECEIVED: 'Recepción confirmada',
  REFERRAL_ACCEPTED: 'Derivación aceptada',
  REFERRAL_RETURNED: 'Derivación devuelta',
  REFERRAL_RESUBMITTED: 'Derivación reenviada',
  REFERRAL_CLOSED: 'Derivación cerrada',
  RECEIPT_OVERDUE: 'Recepción vencida',
  DEADLINE_EXCEEDED: 'Plazo vencido',
  'Pending and overdue': 'Pendientes y vencidas',
  'Referrals that wait for your facility to confirm the receipt or to review them. Overdue ones first.':
    'Derivaciones que esperan que tu centro confirme la recepción o las revise. Primero las vencidas.',
  Refresh: 'Actualizar',
  'Nothing is waiting for your facility.': 'No hay nada pendiente para tu centro.',
  '{count} pending, {overdue} overdue': '{count} pendientes, {overdue} vencidas',
  Stage: 'Etapa',
  'Waiting since': 'Espera desde',
  Deadline: 'Fecha límite',
  Elapsed: 'Tiempo transcurrido',
  '{hours} h': '{hours} h',
  Overdue: 'Vencida',
  'In time': 'A tiempo',
  'Waiting for receipt': 'Espera recepción',
  'Waiting for review': 'Espera revisión',
  'We could not load the pending referrals.': 'No pudimos cargar las derivaciones pendientes.',
  'Live alerts on': 'Alertas en vivo activas',
  'Live alerts off': 'Alertas en vivo desconectadas',
  'Referral {id} passed its deadline: {stage}.': 'La derivación {id} venció su plazo: {stage}.',
}

const english: Record<string, string> = {
  PATIENT: 'Patient',
  ORIGINATING_PHYSICIAN: 'Originating physician',
  ORIGINATING_COORDINATOR: 'Originating coordinator',
  RECEIVING_COORDINATOR: 'Receiving coordinator',
  SUPERVISOR: 'Supervisor',
  ADMIN: 'Administrator',
  AUDITOR: 'Auditor',
  SYSTEM: 'System',
  REFERRAL_SUBMITTED: 'Referral submitted',
  REFERRAL_RECEIVED: 'Receipt confirmed',
  REFERRAL_ACCEPTED: 'Referral accepted',
  REFERRAL_RETURNED: 'Referral returned',
  REFERRAL_RESUBMITTED: 'Referral resubmitted',
  REFERRAL_CLOSED: 'Referral closed',
  RECEIPT_OVERDUE: 'Receipt overdue',
  DEADLINE_EXCEEDED: 'Deadline exceeded',
  SUBMITTED: 'Submitted',
  RECEIVED: 'Received',
  ACCEPTED: 'Accepted',
  RETURNED: 'Returned',
  RESUBMITTED: 'Resubmitted',
  CLOSED: 'Closed',
  INTERNAL: 'Internal',
  EXTERNAL: 'External',
  ACTIVE: 'Active',
  INACTIVE: 'Inactive',
  PRIMARY: 'Primary',
  SECONDARY: 'Secondary',
  TERTIARY: 'Tertiary',
  FEMALE: 'Female',
  MALE: 'Male',
}

type Translate = (text: string, values?: Record<string, string>) => string

interface LanguageContext {
  language: Language
  setLanguage: (language: Language) => void
  t: Translate
}

const Context = createContext<LanguageContext | null>(null)
const STORAGE_KEY = 'meditrack.language'

function savedLanguage(): Language {
  try {
    return localStorage.getItem(STORAGE_KEY) === 'es' ? 'es' : 'en'
  } catch {
    return 'en'
  }
}

export function LanguageProvider({ children, initial }: { children: ReactNode; initial?: Language }) {
  const [language, setLanguage] = useState<Language>(initial ?? savedLanguage)

  useEffect(() => {
    document.documentElement.lang = language
    try {
      localStorage.setItem(STORAGE_KEY, language)
    } catch {
      // The choice only lasts for this visit
    }
  }, [language])

  const t: Translate = (text, values) => {
    let result = (language === 'es' ? spanish[text] : english[text]) ?? text
    for (const [name, value] of Object.entries(values ?? {})) result = result.replace(`{${name}}`, value)
    return result
  }

  return <Context.Provider value={{ language, setLanguage, t }}>{children}</Context.Provider>
}

// oxlint-disable-next-line react/only-export-components
export function useLanguage() {
  const context = useContext(Context)
  if (!context) throw new Error('useLanguage needs a LanguageProvider')
  return context
}
