import Backbone from 'backbone'

export default Backbone.Model.extend({

  defaults: {
    value: ''
  },

  uris: {
    environmentalMonitoring: 'http://1',
    experimentalResearch: 'http://2',
    instrumentedNetwork: 'http://3',
    modelling: 'http://4',
    periodicSurvey: 'http://5'
  },

  initialize () {
    this.on('change:value', this.updateUri)
  },

  updateUri (model, value) {
    this.set('uri', this.uris[value] ? this.uris[value] : '')
  }
})
