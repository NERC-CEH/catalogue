import $ from 'jquery'
import Backbone from 'backbone'
import DataTable from 'datatables.net-bs5'
import { DEFAULT_MAX_RECORDS } from './MetricsReportForm'

/** As many page numbers as the search page shows. */
export const PAGE_BUTTONS = 5

/**
 * The page numbers to show, 1-based, as the search page works them out (search/src/templates/searchPage.js):
 * PAGE_BUTTONS of them around the current page, moved along at either end so there are always that many.
 */
export function pageWindow (page, pages, count = PAGE_BUTTONS) {
  const half = Math.floor(count / 2)
  let start = page - half > 0 ? page - half : 1
  const end = Math.min(start + count - 1, pages)
  if (end - start + 1 < count && start > 1) start = Math.max(1, end - count + 1)
  return { start, end }
}

/**
 * Paging drawn as the search page draws it: « 1 2 3 4 5 », with the current and any disabled button as
 * <span class="page-link">, the others as <a class="page-link">, so the search page's styling
 * (.results__footer .pagination) applies. Registered under its own name and chosen only by this table,
 * so the upload page's tables keep DataTables' own buttons.
 */
const ARIA_LABELS = { previous: 'Previous', next: 'Next' }
DataTable.ext.renderer.pagingButton.metricsReport = function (settings, buttonType, content, active, disabled) {
  const li = $('<li>').addClass(['dt-paging-button', 'page-item', active && 'active', disabled && 'disabled'].filter(Boolean).join(' '))
  // A page number's button: DataTables gives it as the page's 0-based index
  if (typeof buttonType === 'number') li.attr('data-page', buttonType + 1)
  let link
  if (active) {
    li.attr('aria-current', 'page')
    link = $('<span class="page-link">').html(content)
  } else if (disabled || buttonType === 'ellipsis') {
    link = $('<span class="page-link" aria-hidden="true">').html(content)
  } else {
    link = $('<a class="page-link" href="#">').html(content)
    if (ARIA_LABELS[buttonType]) link.attr('aria-label', ARIA_LABELS[buttonType])
  }
  link.appendTo(li)
  return { display: li, clicker: link }
}

/**
 * The buttons in a <nav><ul class="pagination mb-0">, as on the search page. DataTables is asked for
 * every page number (see `buttons` below), as its own window adds "…" where it is cut short; only those
 * in the search page's window are kept.
 */
DataTable.ext.renderer.pagingContainer.metricsReport = function (settings, buttons) {
  const { page, pages } = new DataTable.Api(settings).page.info()
  const { start, end } = pageWindow(page + 1, pages)
  const shown = buttons.filter(button => {
    const number = Number($(button).attr('data-page'))
    return !number || (number >= start && number <= end)
  })
  return $('<nav aria-label="Report results pagination">').append($('<ul class="pagination mb-0">').append(shown))
}

export const PAGE_LENGTH = 25
export const PAGE_LENGTHS = [10, 25, 50, 100]

/**
 * The most pages a report can have: the most documents at the shortest page length. DataTables is
 * asked for this many page numbers, which is every page, so it adds no "…".
 *
 * It must be a real count, not "unlimited": when the paging does not fit on one line, DataTables draws
 * it again with 2 fewer buttons, until it fits or is down to 1. From Number.MAX_SAFE_INTEGER that is
 * never, and the call stack overflowed.
 */
export const maxPages = maxRecords => Math.ceil(maxRecords / Math.min(...PAGE_LENGTHS))

/**
 * The most documents a report can have: the "No. of records" input's max, which the page sets from the
 * server's limit (MetricsService.MAX_REPORT_LIMIT), as MetricsReportForm.maxRecords() reads it, so
 * raising the server's limit raises this too. DEFAULT_MAX_RECORDS if the page has no such input.
 */
export function maxRecordsOnPage () {
  const max = parseInt($('input[name=noOfRecords]').attr('max'), 10)
  return Number.isInteger(max) && max > 0 ? max : DEFAULT_MAX_RECORDS
}
export const NO_RECORDS = 'No records match these filters.'
export const LOADING_RECORDS = 'Loading results…'

const COLUMNS = ['document', 'docTitle', 'recordType', 'views', 'downloads']

/**
 * The report's rows, shown a page at a time. The server returns every row of the report (at most
 * "Number of documents to show"), already in the order chosen on the form, so paging is done here,
 * in the browser, by DataTables. Its own sorting and search box are turned off: the form's Order By
 * and filters are the only way to change the report, so the table cannot disagree with the form.
 */
export default Backbone.View.extend({

  initialize () {
    this.dataTable = new DataTable(this.el, {
      // The page renders no rows: the first report is fetched once the page has loaded
      data: [],
      columns: COLUMNS.map(name => ({
        data: name,
        // DataTables writes cells as HTML and titles come from depositors: show them as text
        render: DataTable.render.text(),
        className: name === 'docTitle' ? '' : 'text-nowrap'
      })),
      // Keep the server's order (the form's Order By / Ordering)
      ordering: false,
      searching: false,
      paging: true,
      pagingType: 'simple_numbers',
      pageLength: PAGE_LENGTH,
      lengthMenu: PAGE_LENGTHS,
      autoWidth: false,
      renderer: {
        header: 'bootstrap',
        footer: 'bootstrap',
        layout: 'bootstrap',
        pagingContainer: 'metricsReport',
        pagingButton: 'metricsReport'
      },
      layout: {
        topStart: 'info',
        topEnd: 'pageLength',
        bottomStart: null,
        bottomEnd: null,
        bottom: {
          className: 'results__footer mt-3',
          features: [{
            // Every page number, with no "…": the container keeps the search page's window of them
            paging: { type: 'simple_numbers', buttons: maxPages(maxRecordsOnPage()), boundaryNumbers: false }
          }]
        }
      },
      language: {
        lengthMenu: 'Show _MENU_ per page',
        info: 'Showing _START_ to _END_ of _TOTAL_ documents',
        infoEmpty: 'No documents',
        emptyTable: NO_RECORDS,
        paginate: { previous: '<span aria-hidden="true">&laquo;</span>', next: '<span aria-hidden="true">&raquo;</span>' }
      }
    })

    // The paging links are not real links: DataTables changes the page, the browser must not follow "#"
    this.$el.closest('.dt-container').on('click', '.dt-paging a.page-link', event => event.preventDefault())

    this.listenTo(this.model, 'request', this.renderLoading)
    this.listenTo(this.model, 'sync', this.render)
    // A failed report replaces the old rows, which no longer match the filters (dri-one #461)
    this.listenTo(this.model, 'error', this.renderError)
  },

  /** Shows the new report from its first page. */
  render () {
    const report = this.model.get('metricsReport')
    if (!report) {
      return this
    }
    // draw() with no argument goes back to page 1, so a new search never opens on a page it no longer has
    this.dataTable.clear().rows.add(report).draw()
    return this
  },

  /**
   * While the first report (or any after an empty one) is fetched, says so instead of "No records
   * match", which would be wrong. A table that has rows keeps them, dimmed, until the new ones come.
   */
  renderLoading () {
    if (this.dataTable.rows().count() > 0) return this
    this.dataTable.clear().draw()
    this.$('tbody').empty().append($('<tr>').append(
      $(`<td colspan="${COLUMNS.length}" class="text-center text-body-secondary">`).append(
        '<span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>',
        document.createTextNode(LOADING_RECORDS))))
    return this
  },

  renderError (model, xhr) {
    const reason = (xhr && (xhr.responseJSON?.detail || xhr.responseJSON?.message || xhr.responseText)) || 'the server did not respond'
    this.dataTable.clear().draw()
    // Written over DataTables' "no rows" row; the next search's draw() replaces it
    this.$('tbody').empty().append($('<tr>').append(
      $(`<td colspan="${COLUMNS.length}" class="text-danger">`).text(`The report could not be produced: ${reason}`)))
  },

  remove () {
    this.dataTable?.destroy()
    this.dataTable = null
    return Backbone.View.prototype.remove.call(this)
  }
})
