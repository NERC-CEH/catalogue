import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import $ from 'jquery'
import MetricsReportApp from '../src/MetricsReportApp'
import MetricsReportResults, { NO_RECORDS, PAGE_BUTTONS, PAGE_LENGTH, maxPages, maxRecordsOnPage } from '../src/MetricsReportResults'
import { DEFAULT_MAX_RECORDS } from '../src/MetricsReportForm'

/** The server returns every row of the report; the table shows them a page at a time. */
describe('MetricsReportResults pagination', () => {
  let app
  let results
  let $style

  const rows = (n, prefix = 'doc') => Array.from({ length: n }, (_v, i) => ({
    document: `${prefix}${i + 1}`, docTitle: `Title ${i + 1}`, recordType: 'dataset', views: '1', downloads: String(n - i)
  }))
  const tableHtml = (bodyRows = '') => `
    <table id="mt">
      <thead><tr><th>Document ID</th><th>Title</th><th>Type</th><th>Views</th><th>Downloads</th></tr></thead>
      <tbody>${bodyRows}</tbody>
    </table>`
  const shownIds = () => results.$('tbody tr').map((_i, tr) => $(tr).find('td').first().text()).get()
  const info = () => $('.dt-info').text()
  const sync = report => {
    app.set({ metricsReport: report }, { silent: true })
    app.trigger('sync', app, {}, {})
  }

  beforeEach(() => {
    // The specs have no Bootstrap stylesheet, so the paging's <li>s would stack one under another.
    // DataTables takes paging taller than one line as not fitting, and drops page numbers until it
    // fits: down to the current page alone. Laid out in a line, as Bootstrap's .pagination does.
    $style = $('<style>.pagination { display: flex; flex-wrap: nowrap; list-style: none; padding: 0; margin: 0 }</style>')
      .appendTo(document.head)
    $(document.body).html(tableHtml())
    app = new MetricsReportApp()
    results = new MetricsReportResults({ el: '#mt', model: app })
  })

  afterEach(() => {
    results.remove()
    $(document.body).empty()
    $style.remove()
  })

  it(`shows the first ${PAGE_LENGTH} rows, in the server's order`, () => {
    sync(rows(60))
    expect(shownIds()).toEqual(rows(PAGE_LENGTH).map(r => r.document))
    expect(info()).toContain(`Showing 1 to ${PAGE_LENGTH} of 60 documents`)
  })

  it('moves between pages', () => {
    sync(rows(60))
    results.dataTable.page('next').draw('page')
    expect(shownIds()[0]).toBe(`doc${PAGE_LENGTH + 1}`)
    results.dataTable.page('last').draw('page')
    expect(shownIds()).toEqual(['doc51', 'doc52', 'doc53', 'doc54', 'doc55', 'doc56', 'doc57', 'doc58', 'doc59', 'doc60'])
  })

  const pagingText = () => $('.results__footer .pagination li').map((_i, li) => $(li).text().trim()).get()

  it('draws the paging as the search page does: « 1 2 3 4 5 »', () => {
    sync(rows(PAGE_LENGTH * 10))
    expect(pagingText()).toEqual(['«', '1', '2', '3', '4', '5', '»'])
    const pagination = $('.results__footer nav .pagination.mb-0')
    expect(pagination.find('li.active[aria-current=page] > span.page-link').text()).toBe('1')
    expect(pagination.find('li.disabled > span.page-link').text()).toBe('«')
    expect(pagination.find('a.page-link[aria-label=Next]').length).toBe(1)
    expect(pagination.find('button').length).toBe(0)
  })

  it(`keeps ${PAGE_BUTTONS} page numbers around the current page, with no first or last page`, () => {
    sync(rows(PAGE_LENGTH * 10))
    results.dataTable.page(5).draw('page') // the 6th page
    expect(pagingText()).toEqual(['«', '4', '5', '6', '7', '8', '»'])
    results.dataTable.page('last').draw('page')
    expect(pagingText()).toEqual(['«', '6', '7', '8', '9', '10', '»'])
    expect($('.results__footer .pagination li.disabled').last().text().trim()).toBe('»')
  })

  // DataTables' Bootstrap 5 layout lays rows out with Bootstrap's grid (row, col-md-auto me-auto, …),
  // not its own dt-layout-row/dt-layout-start classes, so positions are read from the page's order
  it('puts the info and page length above the table, in that order, and the paging in its own row below', () => {
    sync(rows(100))
    results.dataTable.page(1).draw('page')
    const $info = $('.dt-info')
    const $length = $('.dt-length')
    const table = $('#mt')[0]
    const before = (a, b) => Boolean(a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING)
    expect($info.text()).toBe('Showing 26 to 50 of 100 documents')
    expect($length.text()).toContain('per page')
    expect($info.closest('.row')[0]).toBe($length.closest('.row')[0])
    expect(before($info[0], $length[0])).toBe(true)
    expect(before($length[0], table)).toBe(true)
    const footer = $('.results__footer')
    expect(before(table, footer[0])).toBe(true)
    expect(footer.find('.dt-paging').length).toBe(1)
    expect(footer.find('.dt-info, .dt-length').length).toBe(0)
  })

  it('changes page from a paging link without following it', () => {
    sync(rows(60))
    const event = $.Event('click')
    $('.results__footer .pagination a.page-link').filter((_i, a) => $(a).text() === '2').trigger(event)
    expect(event.isDefaultPrevented()).toBe(true)
    expect(shownIds()[0]).toBe(`doc${PAGE_LENGTH + 1}`)
  })

  it('goes back to the first page for a new search', () => {
    sync(rows(60))
    results.dataTable.page('last').draw('page')
    sync(rows(30, 'new'))
    expect(shownIds()[0]).toBe('new1')
    expect(info()).toContain(`Showing 1 to ${PAGE_LENGTH} of 30 documents`)
  })

  it('lets the user choose a longer page', () => {
    sync(rows(60))
    results.dataTable.page.len(50).draw()
    expect(shownIds().length).toBe(50)
  })

  it('does not sort or filter on its own, so it cannot disagree with the form', () => {
    expect($('.dt-search').length).toBe(0)
    expect(results.$('thead th.dt-orderable-asc, thead th.dt-orderable-desc').length).toBe(0)
  })

  it('says no records match when the report is empty', () => {
    sync([])
    expect(results.$('tbody td').map((_i, td) => td.textContent).get()).toEqual([NO_RECORDS])
  })

  it('shows titles as text, not HTML', () => {
    sync([{ document: 'd1', docTitle: '<b>bold</b>', recordType: 'dataset', views: '1', downloads: '1' }])
    expect(results.$('tbody b').length).toBe(0)
    expect(results.$('tbody td').eq(1).text()).toBe('<b>bold</b>')
  })

  it('starts empty: the page renders no rows, the first report is fetched', () => {
    expect(results.dataTable.rows().count()).toBe(0)
  })

  it('asks for every page of the largest report the page allows', () => {
    $(document.body).append('<input name="noOfRecords" max="5000">')
    expect(maxRecordsOnPage()).toBe(5000)
    expect(maxPages(5000)).toBe(500)
  })

  it('falls back to the default maximum when the page has no limit', () => {
    expect(maxRecordsOnPage()).toBe(DEFAULT_MAX_RECORDS)
  })

})
