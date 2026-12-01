import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import $ from 'jquery'
import MetricsReportApp from '../src/MetricsReportApp'
import MetricsReportForm, {
  DATE_ORDER_ERROR, DOC_ID_ERROR, END_DATE_ERROR, ORDER_BY_ERROR, ORDERING_ERROR, RECORD_TYPE_ERROR,
  START_DATE_ERROR, isValidDate, noOfRecordsError
} from '../src/MetricsReportForm'

/** Every field is checked before a search, and each error is shown under its field the same way as the document ID's. */
describe('MetricsReportForm validation', () => {
  let model
  let view

  beforeEach(() => {
    // Text inputs, not date/number ones, so a test can type any value
    $(document.body).html(`
      <form id="mf" novalidate>
        <input name="docId" value=""><div id="docIdFeedback" class="invalid-feedback"></div>
        <input type="checkbox" name="recordType" value="dataset">
        <input type="checkbox" name="recordType" value="service">
        <div id="recordTypeFeedback" class="invalid-feedback"></div>
        <input name="startDate" value="2025-12-01"><div id="startDateFeedback" class="invalid-feedback"></div>
        <input name="endDate" value="2026-12-01"><div id="endDateFeedback" class="invalid-feedback"></div>
        <select name="orderBy"><option value="docId">Document ID</option><option value="downloads" selected>Downloads</option><option value="title">Title</option></select>
        <div id="orderByFeedback" class="invalid-feedback"></div>
        <select name="ordering"><option value="ascending">Ascending</option><option value="descending" selected>Descending</option><option value="up">Up</option></select>
        <div id="orderingFeedback" class="invalid-feedback"></div>
        <input name="noOfRecords" value="100" max="1000"><div id="noOfRecordsFeedback" class="invalid-feedback"></div>
      </form>`)
    model = new MetricsReportApp()
    vi.spyOn(model, 'fetch').mockImplementation(() => {})
    view = new MetricsReportForm({ el: '#mf', model })
  })

  afterEach(() => $(document.body).empty())

  const submit = () => view.onSubmit({ preventDefault: vi.fn() })
  const feedback = name => $(`#${name}Feedback`)
  const expectError = (name, message) => {
    expect(model.fetch).not.toHaveBeenCalled()
    expect(feedback(name).text()).toBe(message)
    expect(feedback(name).hasClass('d-block')).toBe(true)
    $(`[name=${name}]`).each((_i, el) => {
      expect($(el).hasClass('is-invalid')).toBe(true)
      expect($(el).attr('aria-invalid')).toBe('true')
    })
  }

  it('searches when every field is valid', () => {
    submit()
    expect(model.fetch).toHaveBeenCalledTimes(1)
    expect(view.$('.is-invalid').length).toBe(0)
    expect(model.get('orderBy')).toBe('downloads')
    expect(model.get('ordering')).toBe('descending')
  })

  it('searches with the dates left empty', () => {
    $('[name=startDate]').val('')
    $('[name=endDate]').val('')
    submit()
    expect(model.fetch).toHaveBeenCalledTimes(1)
  })

  it.each(['2025-13-01', '2025-02-30', '01/12/2025', 'yesterday', '202512-01-01', '20251-01-01', '0999-12-31'])(
    'rejects the From date %s', bad => {
      $('[name=startDate]').val(bad)
      submit()
      expectError('startDate', START_DATE_ERROR)
    })

  it.each(['2026-00-10', '275760-09-13'])('rejects the To date %s', bad => {
    $('[name=endDate]').val(bad)
    submit()
    expectError('endDate', END_DATE_ERROR)
  })

  it('shows a 6-digit year as wrong while it is typed', () => {
    $('[name=startDate]').val('202612-01-01').trigger('input')
    expect(feedback('startDate').text()).toBe(START_DATE_ERROR)
    $('[name=startDate]').val('2026-01-01').trigger('input')
    expect(feedback('startDate').text()).toBe('')
  })

  it('rejects a date the browser reports as out of range', () => {
    const input = $('[name=startDate]').get(0)
    Object.defineProperty(input, 'validity', { value: { rangeOverflow: true } })
    submit()
    expectError('startDate', START_DATE_ERROR)
  })

  it('rejects a From date after the To date, under the To date', () => {
    $('[name=startDate]').val('2026-12-02')
    submit()
    expectError('endDate', DATE_ORDER_ERROR)
  })

  it('accepts the same From and To date', () => {
    $('[name=startDate]').val('2026-12-01')
    submit()
    expect(model.fetch).toHaveBeenCalledTimes(1)
  })

  it('rejects an unknown order', () => {
    $('[name=orderBy]').val('title')
    submit()
    expectError('orderBy', ORDER_BY_ERROR)
  })

  it('rejects an unknown ordering', () => {
    $('[name=ordering]').val('up')
    submit()
    expectError('ordering', ORDERING_ERROR)
  })

  it('rejects an unknown record type', () => {
    $('[name=recordType][value=service]').prop('checked', true)
    submit()
    expectError('recordType', RECORD_TYPE_ERROR)
  })

  it.each(['0', '-5', '1.5', 'abc', '1001'])('rejects %s documents', bad => {
    $('[name=noOfRecords]').val(bad)
    submit()
    expectError('noOfRecords', noOfRecordsError(1000))
  })

  it('accepts the maximum number of documents', () => {
    $('[name=noOfRecords]').val('1000')
    submit()
    expect(model.fetch).toHaveBeenCalledTimes(1)
  })

  it('shows every error at once, the same way as the document ID one', () => {
    $('[name=docId]').val('abc')
    $('[name=startDate]').val('nope')
    $('[name=noOfRecords]').val('0')
    submit()
    expectError('docId', DOC_ID_ERROR)
    expectError('startDate', START_DATE_ERROR)
    expectError('noOfRecords', noOfRecordsError(1000))
  })

  it('clears a field\'s error when it is edited', () => {
    $('[name=noOfRecords]').val('0')
    submit()
    $('[name=noOfRecords]').val('5').trigger('input')
    expect($('[name=noOfRecords]').hasClass('is-invalid')).toBe(false)
    expect(feedback('noOfRecords').text()).toBe('')
  })

  it('shows a server rejection under its field', () => {
    model.trigger('error', model, { responseJSON: { message: `400 ${ORDERING_ERROR}` } })
    expect(feedback('ordering').text()).toBe(ORDERING_ERROR)
    expect($('[name=ordering]').hasClass('is-invalid')).toBe(true)
  })

  it('isValidDate accepts only real dates with a 4-digit year', () => {
    expect(isValidDate('2024-02-29')).toBe(true)
    expect(isValidDate('2025-02-29')).toBe(false)
    expect(isValidDate('2025-1-01')).toBe(false)
    expect(isValidDate('202612-01-01')).toBe(false)
    expect(isValidDate('9999-12-31')).toBe(true)
    expect(isValidDate('0999-12-31')).toBe(false)
  })
})
