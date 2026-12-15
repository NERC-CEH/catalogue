import { afterEach, describe, expect, it } from 'vitest'
import { ContactView } from '../../editor/src/views'
import { Contact } from '../../editor/src/models'
/**
 * Bootstrap floats a legend across its fieldset and clears only the element straight after it. In a
 * contact's Person group that element is "Find a person", which an organisation's contact
 * (custodian, publisher, distributor) hides, so nothing cleared the legend's float and the Name row
 * was squeezed into the zero-width space beside it, outside the box (NERC-CEH/dri-one#559).
 *
 * Measured on the stylesheet compiled by scripts/build-test-css.js, as ContrastTest is, with the
 * contact nested as the editor nests it: in the narrow column of a multiline component. Laid out full
 * width, the row is pushed below the legend instead, and the fault doesn't show.
 */
function loadContact (options) {
  // As ChildView renders a contact: into its .dataentry.child
  const el = document.createElement('div')
  el.className = 'dataentry child'
  const view = new ContactView({ el, model: new Contact(), index: 'c1', ...options }).render()
  return new Promise((resolve, reject) => {
    const frame = document.createElement('iframe')
    frame.style.width = '1280px'
    frame.onload = () => resolve(frame)
    frame.onerror = reject
    frame.srcdoc = `<!doctype html><html><head>
      <link rel="stylesheet" href="/build/test-css/base.css">
      </head><body><main><div id="search" class="container"><div class="editor">
      <div id="editor" class="editor-body container-fluid"><div class="component multiline visible"><div class="row">
        <div class="col-md-3"><label>Distributor contact</label></div>
        <div class="col-md-9"><div class="existing"><div class="row"><div class="editor-remove">
          ${view.el.outerHTML}
          <div><button class="editor-button-remove remove"></button></div>
        </div></div></div></div>
      </div></div></div>
      </div></div></main></body></html>`
    document.body.appendChild(frame)
  })
}

describe('A contact\'s Person group', () => {
  let frame

  afterEach(() => frame.remove())

  const layoutOf = frame => {
    const group = frame.contentDocument.querySelector('.contact-group-person')
    const box = element => element.getBoundingClientRect()
    return { group: box(group), legend: box(group.querySelector(':scope > legend')), name: box(group.querySelector('.contactName')) }
  }

  ;[
    ['with the person look-up', {}],
    ['without it, as an organisation\'s contact has', { roleDefault: 'distributor', personLookup: false }]
  ].forEach(([description, options]) => {
    it(`lays the Name row out beneath its heading, across the box, ${description}`, async () => {
      frame = await loadContact(options)
      const { group, legend, name } = layoutOf(frame)

      expect(name.top).toBeGreaterThanOrEqual(legend.bottom)
      expect(name.left).toBeLessThan(group.left + 50)
      expect(name.width).toBeGreaterThan(group.width * 0.8)
    })
  })
})
