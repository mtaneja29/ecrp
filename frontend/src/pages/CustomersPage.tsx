import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router'
import { api } from '../api'
import { BANDS } from '../bands'
import { CustomerTable } from '../components/CustomerTable'
import { Icon } from '../components/Icon'
import { LoadProblem } from '../components/LoadProblem'
import { RiskChart } from '../components/RiskChart'
import { SearchBox } from '../components/SearchBox'
import { focusMain } from '../focusMain'
import { plural, whole } from '../format'
import { useMessage } from '../messages'
import { useSession } from '../session'
import type { BandFilter, DashboardView } from '../types'
import { useAction } from '../useAction'
import { reloadAll, useLoad } from '../useLoad'

const ROWS_PER_PAGE = 20 // PAGE_SIZE in the backend's DashboardServiceImpl
const MAX_PAGE = 100_000_000 // the API can't read a much larger number; it shows the last page anyway
const TABS: BandFilter[] = ['HIGH', 'MEDIUM', 'LOW', 'ALL']

// how far down the list was when a customer was opened, so that the way back leads to the same place
let placeInList = { address: '', scrollY: 0 }

export function CustomersPage() {
  const { band, search, page, show } = useListAddress()
  const list = useLoad(() => api.customers(band, search, page), `${band} ${page} ${search}`)
  const chart = useLoad(api.chart, 'chart')
  const [markedPercent, setMarkedPercent] = useState<number | null>(null)
  const frame = useRef<HTMLElement>(null)

  const address = useLocation().search
  const problem = list.error ?? chart.error
  const view = list.data
  const isShown = view !== null && chart.data !== null

  // only possible once the rows are there; before that the page is too short to scroll
  useEffect(() => {
    if (isShown && address === placeInList.address) {
      window.scrollTo(0, placeInList.scrollY)
      placeInList = { address: '', scrollY: 0 }
    }
  }, [isShown])

  function turnPage(newPage: number) {
    show({ page: newPage })
    // the buttons are at the bottom, so go up to the first new row
    frame.current!.querySelector('.filters')!.scrollIntoView()
  }

  return (
    <>
      <title>Customers | ECRP</title>
      <div className="head">
        <h1>Customers</h1>
        {view !== null && view.counts.totalCustomers > 0 && <RescanButton />}
      </div>

      {problem !== null
        ? <LoadProblem message={problem.message} onRetry={reloadAll} />
        : view === null || chart.data === null
          ? <p className="notice late">Loading customers…</p>
          : view.counts.all.total === 0
            ? <NothingScored totalCustomers={view.counts.totalCustomers} />
            : (
              <section className="frame" aria-label="Customers by churn risk" ref={frame}>
                {view.counts.totalCustomers > view.counts.all.total && (
                  <p className="unscored">
                    Not scored yet, so missing here: {plural(view.counts.totalCustomers - view.counts.all.total, 'customer')}.
                    Re-run predictions to add them.
                  </p>
                )}
                <RiskChart steps={chart.data} counts={view.counts} band={band} markedPercent={markedPercent}
                  onChoose={(newBand) => show({ band: newBand })} />
                <div className="filters">
                  <div className="tabs" role="group" aria-label="Show risk band">
                    {TABS.map((tab) => (
                      <button key={tab} type="button" aria-pressed={tab === band} onClick={() => show({ band: tab })}>
                        {tab === 'ALL' ? 'All' : BANDS[tab].name}
                      </button>
                    ))}
                  </div>
                  <SearchBox value={search}
                    // a new search looks at everyone; after that the tabs can narrow it down
                    onSearch={(text) => show({ search: text, band: search === '' ? 'ALL' : band })} />
                </div>
                <div aria-busy={list.loading}>
                  {view.rows.length === 0
                    // while loading, these are still the rows of the last search
                    ? list.loading ? <p className="notice late">Searching…</p> : <NoRows band={band} search={search} onSearchAll={() => { focusMain(); show({ band: 'ALL' }) }} />
                    : <CustomerTable rows={view.rows} onMark={setMarkedPercent}
                        onOpen={() => { placeInList = { address, scrollY: window.scrollY } }} />}
                </div>
                {/* always here, so that a screen reader reads out the result of a search */}
                <p className="hidden-label" role="status">
                  {view.rows.length === 0 ? 'No customers found' : 'Customers ' + rangeOf(view)}
                </p>
                {view.rows.length > 0 && <Pager view={view} onTurn={turnPage} />}
              </section>
            )}
    </>
  )
}

/** The tab, search and page are kept in the address, so Back, reload and a shared link show the same list. */
function useListAddress() {
  const [params, setParams] = useSearchParams()
  const band = TABS.find((tab) => tab === params.get('band')?.toUpperCase()) ?? 'HIGH'
  const search = params.get('search') ?? ''
  // people count pages from 1, the API from 0
  const page = Math.min(MAX_PAGE, Math.max(1, parseInt(params.get('page') ?? '1') || 1)) - 1

  // whoever changes the band or the search wants to see the first page of it
  function show(change: { band?: BandFilter; search?: string; page?: number }) {
    const next = { band, search, page: 0, ...change }
    if (next.band === band && next.search === search && next.page === page) {
      return // otherwise Back would have to go through the same list twice
    }
    const address = new URLSearchParams({ band: next.band.toLowerCase() })
    if (next.search !== '') address.set('search', next.search)
    if (next.page > 0) address.set('page', String(next.page + 1))
    // replace: otherwise Back would go through the search letter by letter
    setParams(address, { replace: change.search !== undefined })
  }

  return { band, search, page, show }
}

function RescanButton() {
  const { user } = useSession()
  const { busy, run } = useAction()
  const showMessage = useMessage()

  if (user?.role === 'DEMO') {
    return null
  }

  async function rescan() {
    const { scored } = await api.scan()
    showMessage(`${plural(scored, 'customer')} scored again.`)
    reloadAll()
  }

  return (
    <button type="button" className="btn" aria-disabled={busy} onClick={() => run(rescan)}>
      {busy ? 'Scoring customers…' : 'Re-run predictions'}
    </button>
  )
}

function NothingScored({ totalCustomers }: { totalCustomers: number }) {
  const { user } = useSession()
  if (totalCustomers > 0) {
    return (
      <div className="notice">
        <h2>{plural(totalCustomers, 'customer')} loaded, but not scored yet</h2>
        <p>{user?.role === 'DEMO' ? 'An agent has to run the predictions first.' : 'Re-run predictions to see who is likely to leave.'}</p>
      </div>
    )
  }
  return (
    <div className="notice">
      <h2>No customers yet</h2>
      {user?.role === 'ADMIN'
        ? <><p>Upload a CSV file and every customer in it gets a churn risk.</p><Link className="btn" to="/upload">Upload customers</Link></>
        : <p>They appear here once the admin has uploaded them.</p>}
    </div>
  )
}

function NoRows({ band, search, onSearchAll }: { band: BandFilter; search: string; onSearchAll: () => void }) {
  const where = band === 'ALL' ? '' : ` at ${BANDS[band].name.toLowerCase()} risk`
  if (search === '') {
    return <div className="notice"><p>No customers{where}.</p></div>
  }
  return (
    <div className="notice">
      <p>No customer ID{where} contains “{search}”.</p>
      {band !== 'ALL' && <button type="button" className="btn plain" onClick={onSearchAll}>Search all customers</button>}
    </div>
  )
}

function Pager({ view, onTurn }: { view: DashboardView; onTurn: (page: number) => void }) {
  const isFirst = view.page === 0
  const isLast = view.page + 1 >= view.totalPages
  // aria-disabled, because a disabled button loses the keyboard when the last page is reached
  return (
    <nav className="pager" aria-label="Pages">
      <span>{rangeOf(view)}</span>
      <button type="button" className="quiet" aria-disabled={isFirst} onClick={() => isFirst || onTurn(view.page - 1)}>
        <Icon name="back" />Previous
      </button>
      <button type="button" className="quiet" aria-disabled={isLast} onClick={() => isLast || onTurn(view.page + 1)}>
        Next<Icon name="forward" />
      </button>
    </nav>
  )
}

/** "21–40 of 1,409" */
function rangeOf(view: DashboardView): string {
  const first = view.page * ROWS_PER_PAGE + 1
  return `${whole(first)}–${whole(first + view.rows.length - 1)} of ${whole(view.totalRows)}`
}
