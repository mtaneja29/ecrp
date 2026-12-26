import { Link } from 'react-router'

export function NotFoundPage() {
  return (
    <div className="notice">
      <title>Page not found | ECRP</title>
      <h1>There is no page here</h1>
      <p>The address may be mistyped.</p>
      <Link className="btn" to="/">Go to Customers</Link>
    </div>
  )
}
