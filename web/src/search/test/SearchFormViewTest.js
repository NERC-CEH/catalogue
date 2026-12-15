import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import $ from 'jquery'
import { SearchFormView } from '../src/views'
import SearchApp from '../src/SearchApp'

describe('Test SearchFormView', () => {
  let view = null
  let model = null

  // Mirrors templates/html/search.ftlh: both term controls are present in the
  // markup, the textarea starting out disabled and hidden.
  const formHtml = `
    <form id='searchForm'>
      <div class='input-group'>
        <input name='term' type='text' value='rivers' class='form-control'>
        <textarea name='term' rows='4' class='form-control d-none' disabled></textarea>
        <button type='submit' class='btn'></button>
      </div>
      <input type='checkbox' name='semantic' value='true'>
    </form>`

  const build = (attributes = {}) => {
    $(document.body).html(formHtml)
    model = new SearchApp(attributes)
    view = new SearchFormView({
      el: '#searchForm',
      model
    })
  }

  const input = () => $("input[name='term']")
  const textarea = () => $("textarea[name='term']")

  beforeEach(() => build())

  afterEach(() => {
    $(document.body).empty()
  })

  it('View should be defined', () => {
    expect(view).toBeDefined()
  })

  it('reads the displayed term from the term input', () => {
    expect(view.getDisplayedTerm()).toBe('rivers')
  })

  it('prevents the default form submission', () => {
    const e = { preventDefault: vi.fn() }
    view.handleSubmit(e)
    expect(e.preventDefault).toHaveBeenCalled()
  })

  it('clears results and pushes the new term to the model when typing changes it', () => {
    vi.spyOn(model, 'clearResults').mockImplementation(() => {})

    view.handleTyping()

    expect(model.clearResults).toHaveBeenCalled()
    expect(model.get('term')).toBe('rivers')
  })

  it('does nothing when the displayed term already matches the model', () => {
    model.set('term', 'rivers')
    vi.spyOn(model, 'clearResults').mockImplementation(() => {})

    view.handleTyping()

    expect(model.clearResults).not.toHaveBeenCalled()
  })

  describe('keyword mode display', () => {
    it('leaves the input active and the textarea disabled', () => {
      expect(input().prop('disabled')).toBe(false)
      expect(input().hasClass('d-none')).toBe(false)
      expect(textarea().prop('disabled')).toBe(true)
      expect(textarea().hasClass('d-none')).toBe(true)
    })

    it('does not mark the form as being in semantic mode', () => {
      expect(view.$el.hasClass('semantic-mode')).toBe(false)
    })
  })

  describe('semantic mode display', () => {
    beforeEach(() => model.set('semantic', true))

    it('swaps the single line input for the multi row textarea', () => {
      expect(input().prop('disabled')).toBe(true)
      expect(input().hasClass('d-none')).toBe(true)
      expect(textarea().prop('disabled')).toBe(false)
      expect(textarea().hasClass('d-none')).toBe(false)
    })

    it('marks the form as being in semantic mode', () => {
      expect(view.$el.hasClass('semantic-mode')).toBe(true)
    })

    it('carries the typed term across to the textarea', () => {
      expect(textarea().val()).toBe('rivers')
      expect(view.getDisplayedTerm()).toBe('rivers')
    })

    it('carries the term back to the input when semantic mode is turned off', () => {
      textarea().val('rivers in the uplands of Wales')

      model.set('semantic', false)

      expect(input().val()).toBe('rivers in the uplands of Wales')
      expect(view.getDisplayedTerm()).toBe('rivers in the uplands of Wales')
    })

    it('reflects the mode when the page loads already in semantic mode', () => {
      build({ semantic: true })

      expect(textarea().prop('disabled')).toBe(false)
      expect(input().prop('disabled')).toBe(true)
      expect($("[name='semantic']").is(':checked')).toBe(true)
    })
  })

  /*
   * dri-one #569: the swap between the input and the textarea animates the box's height
   * rather than jumping. Which control is live still changes at once (the tests above).
   */
  describe('term box resize animation', () => {
    const fullHeight = (control) => {
      const saved = control.style.cssText
      control.style.cssText = ''
      const height = control.offsetHeight
      control.style.cssText = saved
      return height
    }

    afterEach(() => vi.restoreAllMocks())

    it('grows the textarea from the height of the input it replaces', () => {
      const inputHeight = input()[0].offsetHeight

      model.set('semantic', true)

      const style = textarea()[0].style
      expect(style.transition).toContain('height')
      expect(style.height).toBe(`${fullHeight(textarea()[0])}px`)
      expect(fullHeight(textarea()[0])).toBeGreaterThan(inputHeight)
    })

    it('shrinks back into the input when semantic mode is turned off', () => {
      model.set('semantic', true)
      textarea()[0].dispatchEvent(new TransitionEvent('transitionend', { propertyName: 'height' }))
      const textareaHeight = textarea()[0].offsetHeight

      model.set('semantic', false)

      expect(input()[0].style.transition).toContain('height')
      expect(textareaHeight).toBeGreaterThan(fullHeight(input()[0]))
    })

    it('hands the height back to the stylesheet once the animation ends', () => {
      model.set('semantic', true)

      textarea()[0].dispatchEvent(new TransitionEvent('transitionend', { propertyName: 'height' }))

      expect(textarea()[0].style.height).toBe('')
      expect(textarea()[0].style.transition).toBe('')
    })

    it('ignores the end of an unrelated transition', () => {
      model.set('semantic', true)

      textarea()[0].dispatchEvent(new TransitionEvent('transitionend', { propertyName: 'border-color' }))

      expect(textarea()[0].style.transition).toContain('height')
    })

    it('ends the animation even if transitionend never fires', () => {
      vi.useFakeTimers()
      try {
        model.set('semantic', true)

        vi.advanceTimersByTime(1000)

        expect(textarea()[0].style.height).toBe('')
      } finally {
        vi.useRealTimers()
      }
    })

    it('leaves no inline height on a control hidden mid animation', () => {
      model.set('semantic', true)

      model.set('semantic', false)

      expect(textarea()[0].style.height).toBe('')
      expect(textarea()[0].style.transition).toBe('')
    })

    it('does not animate when the page loads already in semantic mode', () => {
      build({ semantic: true })

      expect(textarea()[0].style.height).toBe('')
      expect(textarea()[0].style.transition).toBe('')
    })

    it('does not animate when the user prefers reduced motion', () => {
      vi.spyOn(window, 'matchMedia').mockImplementation(query => ({
        matches: query === '(prefers-reduced-motion: reduce)'
      }))

      model.set('semantic', true)

      expect(textarea()[0].style.height).toBe('')
      expect(textarea()[0].style.transition).toBe('')
    })
  })

  describe('semantic mode query submission', () => {
    beforeEach(() => {
      model.set({ semantic: true, term: 'rivers' })
      textarea().val('rivers in the uplands of Wales')
    })

    it('does not put the typed term on the model while typing', () => {
      view.handleTyping()

      expect(model.get('term')).toBe('rivers')
    })

    it('leaves the already rendered results alone while typing', () => {
      vi.spyOn(model, 'clearResults').mockImplementation(() => {})

      view.handleTyping()

      expect(model.clearResults).not.toHaveBeenCalled()
    })

    it('flags the query as pending while it is unsubmitted', () => {
      view.handleTyping()

      expect(view.$el.hasClass('term-pending')).toBe(true)
    })

    it('clears the pending flag once the query is submitted', () => {
      view.handleTyping()

      view.handleSubmit({ preventDefault: vi.fn() })

      expect(view.$el.hasClass('term-pending')).toBe(false)
    })

    it('clears the pending flag when the typing is reverted', () => {
      view.handleTyping()

      textarea().val('rivers')
      view.handleTyping()

      expect(view.$el.hasClass('term-pending')).toBe(false)
    })

    it('puts the typed term on the model when the form is submitted', () => {
      const e = { preventDefault: vi.fn() }

      view.handleSubmit(e)

      expect(model.get('term')).toBe('rivers in the uplands of Wales')
    })

    it('submits the term when the search button is clicked', () => {
      $('#searchForm button[type=submit]').trigger('click')

      expect(model.get('term')).toBe('rivers in the uplands of Wales')
    })
  })

  /*
   * A textarea never submits its form by itself, so before dri-one #569 Enter only ever added a
   * new line and the button was the only way to run a semantic search.
   */
  describe('keyboard in the semantic textarea', () => {
    const keydown = (init) => {
      const event = new KeyboardEvent('keydown', { bubbles: true, cancelable: true, ...init })
      textarea()[0].dispatchEvent(event)
      return event
    }

    beforeEach(() => {
      model.set({ semantic: true, term: 'rivers' })
      textarea().val('rivers in the uplands of Wales')
    })

    it('runs the search on Enter', () => {
      const event = keydown({ key: 'Enter' })

      expect(event.defaultPrevented).toBe(true)
      expect(model.get('term')).toBe('rivers in the uplands of Wales')
    })

    it('runs the search on Enter even when the term is unchanged, like the button', () => {
      textarea().val('rivers')
      vi.spyOn(model, 'searchNow').mockImplementation(() => {})

      keydown({ key: 'Enter' })

      expect(model.searchNow).toHaveBeenCalled()
    })

    it('leaves Shift+Enter to insert a new line', () => {
      const event = keydown({ key: 'Enter', shiftKey: true })

      expect(event.defaultPrevented).toBe(false)
      expect(model.get('term')).toBe('rivers')
    })

    it('does not search on the Enter that confirms an IME composition', () => {
      const event = keydown({ key: 'Enter', isComposing: true })

      expect(event.defaultPrevented).toBe(false)
      expect(model.get('term')).toBe('rivers')
    })

    it('does not search on the IME confirmation Safari reports as keyCode 229', () => {
      const event = keydown({ key: 'Enter', keyCode: 229 })

      expect(event.defaultPrevented).toBe(false)
      expect(model.get('term')).toBe('rivers')
    })

    it('ignores other keys', () => {
      const event = keydown({ key: 'a' })

      expect(event.defaultPrevented).toBe(false)
      expect(model.get('term')).toBe('rivers')
    })
  })

  describe('semantic checkbox', () => {
    it('puts the checkbox state onto the model', () => {
      $("[name='semantic']").prop('checked', true).trigger('change')

      expect(model.get('semantic')).toBe(true)
    })

    it('commits a term typed but not yet submitted when semantic mode is left', () => {
      model.set({ semantic: true, term: 'rivers' })
      textarea().val('rivers in the uplands of Wales')

      $("[name='semantic']").prop('checked', false).trigger('change')

      expect(model.get('semantic')).toBe(false)
      expect(model.get('term')).toBe('rivers in the uplands of Wales')
    })

    it('follows the model when semantic mode is changed elsewhere', () => {
      model.set('semantic', true)

      expect($("[name='semantic']").is(':checked')).toBe(true)
    })
  })

  describe('term changes made on the model', () => {
    it('updates both term controls so neither goes stale', () => {
      model.set('term', 'soil carbon')

      expect(input().val()).toBe('soil carbon')
      expect(textarea().val()).toBe('soil carbon')
    })

    it('clears both term controls when the term is removed', () => {
      model.set('term', 'soil carbon')

      model.unset('term')

      expect(input().val()).toBe('')
      expect(textarea().val()).toBe('')
    })
  })

  describe('focusTerm', () => {
    it('focuses the input in keyword mode', () => {
      view.focusTerm()

      expect(document.activeElement).toBe(input()[0])
    })

    it('focuses the textarea in semantic mode', () => {
      model.set('semantic', true)

      view.focusTerm()

      expect(document.activeElement).toBe(textarea()[0])
    })
  })

  /*
   * In keyword mode typing already commits the term, so the button is decorative and nobody
   * noticed that submitting a term the model already holds does nothing: Backbone fires no
   * change event when set() is given an identical value, and a search only ever starts from a
   * change event. In semantic mode the term is withheld until submit, so the button is the only
   * trigger there -- and pressing it a second time, or pressing it after the semantic checkbox
   * had already committed the displayed term, silently sent no request at all.
   */
  describe('search button when the term has not changed', () => {
    const submit = () => view.handleSubmit({ preventDefault: vi.fn() })

    it('starts a search even though the model term is unchanged', () => {
      model.set({ semantic: true, term: 'rivers' })
      vi.spyOn(model, 'searchNow').mockImplementation(() => {})

      submit()

      expect(model.searchNow).toHaveBeenCalled()
    })

    it('leaves a genuinely new term to start its own search, so the request is not doubled', () => {
      model.set({ semantic: true, term: 'lakes' })
      textarea().val('rivers') // typed but withheld, as semantic mode does
      vi.spyOn(model, 'searchNow').mockImplementation(() => {})

      submit()

      expect(model.get('term')).toBe('rivers')
      expect(model.searchNow).not.toHaveBeenCalled()
    })

    it('also re-runs a keyword search when the button is pressed again', () => {
      model.set('term', 'rivers')
      vi.spyOn(model, 'searchNow').mockImplementation(() => {})

      submit()

      expect(model.searchNow).toHaveBeenCalled()
    })
  })
})
