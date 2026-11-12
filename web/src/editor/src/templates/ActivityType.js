import _ from 'underscore'

export default _.template(`
<select data-name="value" id="input-activityType" class="form-select">
    <option value="earthObservation">Earth observation</option>
    <option value="environmentalMonitoring">Environmental monitoring scheme</option>
    <option value="experimentalResearch">Experimental research</option>
    <option value="instrumentedNetwork">Instrumented network</option>
    <option value="modelling">Modelling</option>
    <option value="periodicSurvey">Periodic survey</option>
</select>
`)