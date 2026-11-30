import { Link } from 'react-router-dom'
import { Button } from '@/design/ui'

export function NotFoundPage() {
  return (
    <div className="ks-card" style={{ maxWidth: 560, margin: '48px auto', padding: 28, textAlign: 'center' }}>
      <div style={{ fontSize: 34, marginBottom: 8 }} aria-hidden>
        ⌕
      </div>
      <h1 className="ks-h1">Страница не найдена</h1>
      <p className="ks-sm ks-muted" style={{ marginTop: 8 }}>
        Такого адреса нет. Возможно, ссылка устарела или в ней опечатка.
      </p>
      <Link to="/" style={{ display: 'inline-block', marginTop: 18 }}>
        <Button>На главную</Button>
      </Link>
    </div>
  )
}

export function ServerErrorPage({ message }: { message?: string }) {
  return (
    <div className="ks-card" style={{ maxWidth: 560, margin: '48px auto', padding: 28, textAlign: 'center' }}>
      <h1 className="ks-h1">Что-то сломалось</h1>
      <p className="ks-sm ks-muted" style={{ marginTop: 8 }}>
        {message ?? 'Мы уже записали ошибку. Попробуйте обновить страницу.'}
      </p>
      <Button style={{ marginTop: 18 }} onClick={() => window.location.reload()}>
        Повторить
      </Button>
    </div>
  )
}
