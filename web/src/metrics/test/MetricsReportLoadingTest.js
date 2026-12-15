import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import $ from 'jquery'
import MetricsReportApp from '../src/MetricsReportApp'
import MetricsReportForm, { FAILED_STATUS, LOADED_STATUS, LOADING_LABEL } from '../src/MetricsReportForm'

/** OK shows a spinner and "Searching…", and is disabled, until the search ends. */
describe('MetricsReportForm loading', () => {
  let model
  let view

  beforeEach(() => {
    $(document.body).html(`
      <form id="mf" novalidate>
        <input name="startDate" value="2025-12-01">
        <select name="orderBy"><option value="downloads" selected>Downloads</option><option value="views">Views</option></select>
        <button type="submit">
          <span class="metrics-spinner spinner-border spinner-border-sm me-2 d-none" aria-hidden="true"></span>
          <span class="metrics-submit-label">OK</span>
        </button>
        <div id="metrics-status" class="visually-hidden" role="status" aria-live="polite"></div>
      </form>
      <table id="metrics-table"></table>`)
    model = new MetricsReportApp()
    // A fetch that starts (request) but does not end until the test says so
    vi.spyOn(model, 'fetch').mockImplementation(() => model.trigger('request', model, {}, {}))
    view = new MetricsReportForm({ el: '#mf', model })
  })

  afterEach(() => $(document.body).empty())

  const button = () => $('#mf button')
  const label = () => $('#mf .metrics-submit-label')
  const spinner = () => $('#mf .metrics-spinner')
  const submit = () => view.onSubmit({ preventDefault: vi.fn() })

  it('shows loading when OK starts a search', () => {
    submit()
    expect(model.fetch).toHaveBeenCalledTimes(1)
    expect(button().prop('disabled')).toBe(true)
    expect(button().attr('aria-busy')).toBe('true')
    expect(spinner().hasClass('d-none')).toBe(false)
    expect(label().text()).toBe(LOADING_LABEL)
    expect($('#metrics-table').attr('aria-busy')).toBe('true')
    expect($('#metrics-status').text()).toBe(LOADING_LABEL)
  })

  it('stops loading when the search succeeds', () => {
    submit()
    model.trigger('sync', model, {}, {})
    expect(button().prop('disabled')).toBe(false)
    expect(button().attr('aria-busy')).toBeUndefined()
    expect(spinner().hasClass('d-none')).toBe(true)
    expect(label().text()).toBe('OK')
    expect($('#metrics-table').attr('aria-busy')).toBeUndefined()
    expect($('#metrics-status').text()).toBe(LOADED_STATUS)
  })

  it('stops loading when the search fails', () => {
    submit()
    model.trigger('error', model, { status: 500 }, {})
    expect(button().prop('disabled')).toBe(false)
    expect(label().text()).toBe('OK')
    expect($('#metrics-status').text()).toBe(FAILED_STATUS)
  })

  it('searches again when OK is clicked with nothing changed', () => {
    submit()
    model.trigger('sync', model, {}, {})
    submit()
    expect(model.fetch).toHaveBeenCalledTimes(2)
    expect(button().prop('disabled')).toBe(true)
  })

  it('does not start a second search while one is running', () => {
    submit()
    $('[name=orderBy]').val('views')
    submit()
    expect(model.fetch).toHaveBeenCalledTimes(1)
  })

  it('does not show loading when the form is invalid', () => {
    $('[name=startDate]').val('202612-01-01')
    submit()
    expect(model.fetch).not.toHaveBeenCalled()
    expect(button().prop('disabled')).toBe(false)
  })

  it('shows loading for a search not started by OK, e.g. the back button', () => {
    model.set({ orderBy: 'views' })
    expect(button().prop('disabled')).toBe(true)
  })

  it('adds the spinner to a button that has only text', () => {
    button().html('OK')
    submit()
    expect(spinner().length).toBe(1)
    expect(label().text()).toBe(LOADING_LABEL)
    model.trigger('sync', model, {}, {})
    expect(label().text()).toBe('OK')
  })
})
