import Backbone from 'backbone'

export const DEFAULT_MAX_RECORDS = 1000

// The same rules and messages as MetricsReportCriteria.java, so an error looks the same whichever catches it
export const DOC_ID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
/** yyyy-mm-dd with exactly 4 digits of year, so a 5- or 6-digit year is rejected. */
export const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/
/** The same range as the date inputs' min and max in metrics.ftlh. */
export const MIN_DATE = '1000-01-01'
export const MAX_DATE = '9999-12-31'
export const ORDER_BY_VALUES = ['docId', 'downloads', 'views']
export const ORDERING_VALUES = ['ascending', 'descending']
export const RECORD_TYPES = ['dataset', 'nonGeographicDataset', 'model', 'software']

export const DOC_ID_ERROR = 'Enter a valid document ID, e.g. dcfc2081-f42c-4238-93dd-2ce64438b3ea'
export const START_DATE_ERROR = 'Enter a valid From date'
export const END_DATE_ERROR = 'Enter a valid To date'
export const DATE_ORDER_ERROR = 'Enter a To date that is on or after the From date'
export const ORDER_BY_ERROR = 'Choose to order by Document ID, Downloads or Views'
export const ORDERING_ERROR = 'Choose Ascending or Descending ordering'
export const RECORD_TYPE_ERROR = 'Choose only Dataset, Dataset (non geographic), Model or Software'
export const noOfRecordsError = max => `Enter a whole number of documents from 1 to ${max}`

export const LOADING_LABEL = 'Searching…'
export const LOADED_STATUS = 'Search complete'
export const FAILED_STATUS = 'Search failed'
/** The results table, which is outside the form, dimmed while a search runs. */
export const RESULTS_TABLE = '#metrics-table'

const DATE_ERRORS = { startDate: START_DATE_ERROR, endDate: END_DATE_ERROR }

/** True if value is a real yyyy-mm-dd date (not 2026-02-30) with a 4-digit year from 1000. */
export function isValidDate (value) {
  if (!DATE_PATTERN.test(value) || value < MIN_DATE || value > MAX_DATE) return false
  const [year, month, day] = value.split('-').map(Number)
  const date = new Date(Date.UTC(year, month - 1, day))
  return date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
}

export default Backbone.View.extend({
  events: {
    submit: 'onSubmit',
    'input input, select': 'onFieldEdited',
    'change input, select': 'onFieldEdited'
  },

  initialize () {
    this.pending = 0
    this.updateDisplayedInputs(this.model)
    this.listenTo(this.model, 'change', this.updateDisplayedInputs)
    this.listenTo(this.model, 'request', this.showLoading)
    this.listenTo(this.model, 'sync', this.onSearchDone)
    this.listenTo(this.model, 'error', this.onSearchFailed)
  },

  submitButton () {
    return this.$('button[type=submit]')
  },

  /** The button's spinner and label; made if the page's button has only text. */
  buttonParts () {
    const button = this.submitButton()
    let spinner = button.find('.metrics-spinner')
    let label = button.find('.metrics-submit-label')
    if (button.length && !label.length) {
      label = Backbone.$('<span class="metrics-submit-label"></span>').text(button.text().trim() || 'OK')
      button.empty().append(label)
    }
    if (button.length && !spinner.length) {
      spinner = Backbone.$('<span class="metrics-spinner spinner-border spinner-border-sm me-2 d-none" aria-hidden="true"></span>')
        .prependTo(button)
    }
    return { button, spinner, label }
  },

  announce (message) {
    this.$('#metrics-status').text(message)
  },

  /** Disables OK and shows a spinner and "Searching…" until the search ends. */
  showLoading () {
    this.pending += 1
    if (this.pending > 1) return
    const { button, spinner, label } = this.buttonParts()
    if (!button.length) return
    if (this.idleLabel === undefined) this.idleLabel = label.text()
    spinner.removeClass('d-none')
    label.text(LOADING_LABEL)
    button.prop('disabled', true).attr('aria-busy', 'true')
    this.$el.attr('aria-busy', 'true')
    Backbone.$(RESULTS_TABLE).attr('aria-busy', 'true')
    this.announce(LOADING_LABEL)
  },

  hideLoading (status) {
    if (this.pending === 0) return
    this.pending -= 1
    if (this.pending > 0) return
    const { button, spinner, label } = this.buttonParts()
    if (!button.length) return
    spinner.addClass('d-none')
    label.text(this.idleLabel ?? 'OK')
    button.prop('disabled', false).removeAttr('aria-busy')
    this.$el.removeAttr('aria-busy')
    Backbone.$(RESULTS_TABLE).removeAttr('aria-busy')
    this.announce(status)
  },

  onSearchDone () {
    this.hideLoading(LOADED_STATUS)
  },

  onSearchFailed (model, xhr) {
    this.hideLoading(FAILED_STATUS)
    this.showServerError(model, xhr)
  },

  maxRecords () {
    const max = parseInt(this.$('input[name=noOfRecords]').attr('max'), 10)
    return Number.isInteger(max) && max > 0 ? max : DEFAULT_MAX_RECORDS
  },

  /** The trimmed value of the named text input or select, or '' if the form has none. */
  fieldValue (name) {
    return (this.$(`[name=${name}]`).val() || '').trim()
  },

  /**
   * True if the browser itself says the named input is invalid: a date input whose text is not a
   * date has an empty value but reports badInput, and one outside its min/max (e.g. a 6-digit
   * year) reports rangeUnderflow/rangeOverflow.
   */
  browserRejects (name) {
    const validity = this.$(`input[name=${name}]`).get(0)?.validity
    return Boolean(validity && (validity.badInput || validity.rangeUnderflow || validity.rangeOverflow))
  },

  dateError (name) {
    const value = this.fieldValue(name)
    return (value && !isValidDate(value)) || this.browserRejects(name) ? DATE_ERRORS[name] : undefined
  },

  /** Each field that breaks a rule, with its message. An empty field means "no filter". */
  validate () {
    const errors = {}
    const docId = this.fieldValue('docId')
    if (docId && !DOC_ID_PATTERN.test(docId)) errors.docId = DOC_ID_ERROR

    Object.keys(DATE_ERRORS).forEach(name => {
      const error = this.dateError(name)
      if (error) errors[name] = error
    })
    const startDate = this.fieldValue('startDate')
    const endDate = this.fieldValue('endDate')
    if (!errors.startDate && !errors.endDate && startDate && endDate && startDate > endDate) {
      errors.endDate = DATE_ORDER_ERROR
    }

    const orderBy = this.fieldValue('orderBy')
    if (orderBy && !ORDER_BY_VALUES.includes(orderBy)) errors.orderBy = ORDER_BY_ERROR
    const ordering = this.fieldValue('ordering')
    if (ordering && !ORDERING_VALUES.includes(ordering)) errors.ordering = ORDERING_ERROR

    if (this.checkedRecordTypes().some(type => !RECORD_TYPES.includes(type))) errors.recordType = RECORD_TYPE_ERROR

    const noOfRecords = this.fieldValue('noOfRecords')
    const max = this.maxRecords()
    if (this.browserRejects('noOfRecords') ||
        (noOfRecords && (!/^\d+$/.test(noOfRecords) || Number(noOfRecords) < 1 || Number(noOfRecords) > max))) {
      errors.noOfRecords = noOfRecordsError(max)
    }
    return errors
  },

  checkedRecordTypes () {
    return this.$('input[name=recordType]:checked').get().map(el => el.value)
  },

  onSubmit (event) {
    event.preventDefault()
    // A search is already running: OK is disabled, but Enter in a field can still submit
    if (this.pending > 0) return
    this.clearAllErrors()
    const errors = this.validate()
    const invalid = Object.keys(errors)
    if (invalid.length) {
      invalid.forEach(name => this.showError(name, errors[name]))
      this.$(`[name=${invalid[0]}]`).first().trigger('focus')
      return
    }
    const docIdInput = this.$('input[name=docId]')
    const values = {
      ...Object.fromEntries(
        this.$el.serializeArray()
          .filter(({ name }) => this.model.searchFields.includes(name))
          .map(({ name, value }) => [name, value.trim()])
      ),
      ...(docIdInput.length ? { docId: this.fieldValue('docId') } : {}),
      recordType: this.checkedRecordTypes()
    }
    this.model.set(values)
    // Nothing changed means no change event and so no search; OK still searches again, so the
    // results are refreshed and the loading state is seen for every click
    if (!this.model.hasChanged() || !this.model.searchFields.some(field => field in this.model.changed)) {
      this.model.doSearch()
    }
  },

  /** The element an error for the named field is shown in; made, if the page has none, when create is set. */
  feedbackFor (name, create = false) {
    const inputs = this.$(`[name=${name}]`)
    let feedback = this.$(`#${name}Feedback`)
    if (!feedback.length) feedback = inputs.last().siblings('.invalid-feedback')
    if (!feedback.length && inputs.length && create) {
      feedback = Backbone.$(`<div id="${name}Feedback" class="invalid-feedback"></div>`).insertAfter(inputs.last())
    }
    return feedback.first()
  },

  showError (name, message) {
    const inputs = this.$(`[name=${name}]`)
    if (!inputs.length) return
    this.feedbackFor(name, true).text(message).addClass('d-block')
    inputs.addClass('is-invalid').attr('aria-invalid', 'true')
  },

  clearError (name) {
    const inputs = this.$(`[name=${name}]`)
    if (!inputs.length) return
    inputs.removeClass('is-invalid').removeAttr('aria-invalid')
    this.feedbackFor(name).text('').removeClass('d-block')
  },

  clearAllErrors () {
    this.model.searchFields.forEach(name => this.clearError(name))
  },

  // Kept for callers of the old names
  showDocIdError () {
    this.showError('docId', DOC_ID_ERROR)
  },

  clearDocIdError () {
    this.clearError('docId')
  },

  onFieldEdited (event) {
    const name = event.target.name
    if (!name) return
    this.clearError(name)
    // The date order error belongs to both dates, so editing either clears it
    if (name === 'startDate' && this.feedbackFor('endDate').text() === DATE_ORDER_ERROR) this.clearError('endDate')
    // A date with a 5- or 6-digit year is shown as wrong while it is typed, not only on submit
    if (DATE_ERRORS[name]) {
      const error = this.dateError(name)
      if (error) this.showError(name, error)
    }
  },

  /** Shows a 400 from the server under the field it is about, when its message is one of the form's. */
  showServerError (model, xhr) {
    const message = xhr?.responseJSON?.message || xhr?.responseText || ''
    const byMessage = [
      [DOC_ID_ERROR, 'docId'],
      [START_DATE_ERROR, 'startDate'],
      [END_DATE_ERROR, 'endDate'],
      [DATE_ORDER_ERROR, 'endDate'],
      [ORDER_BY_ERROR, 'orderBy'],
      [ORDERING_ERROR, 'ordering'],
      [RECORD_TYPE_ERROR, 'recordType'],
      [noOfRecordsError(this.maxRecords()), 'noOfRecords']
    ]
    const match = byMessage.find(([text]) => message.includes(text))
    if (match) this.showError(match[1], match[0])
  },

  updateDisplayedInputs (model) {
    for (const param in model.changed) {
      if (param === 'recordType') {
        const active = [].concat(model.changed.recordType || [])
        this.$('input[name=recordType]').each((_index, el) => {
          el.checked = active.includes(el.value)
        })
      } else if (this.$(`select[name=${param}]`).length) {
        this.$(`select[name=${param}]`).val(model.changed[param])
      } else if (this.model.searchFields.includes(param)) {
        this.$(`input[name=${param}]`).attr('value', model.changed[param]).val(model.changed[param])
      }
    }
  }
})
