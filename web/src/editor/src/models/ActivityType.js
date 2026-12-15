import Backbone from 'backbone'

export default Backbone.Model.extend({

  defaults: {
    value: ''
  },

  uris: {
    citizenScience : 'http://1',
    earthObservation : 'http://2',
    environmentalMonitoring : 'http://3',
    experimentalResearch : 'http://4',
    instrumentedNetwork : 'http://5',
    instrumentedSite : 'http://6',
    modelling : 'http://7',
    periodicSurvey : 'http://8'
  },

  initialize () {
    this.on('change:value', this.updateUri)
  },

  updateUri (model, value) {
    this.set('uri', this.uris[value] ? this.uris[value] : '')
  }
})
