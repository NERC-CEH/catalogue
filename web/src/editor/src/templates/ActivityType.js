import _ from 'underscore'

export default _.template(`
<select data-name="value" class="styledSelect" id="input-researchActivityType" <%- data.disabled%>>
    <button>
      <selectedcontent></selectedcontent>
    </button>
    <option value="unknown"> -- Choose an option -- </option>
    <option value="citizenScience">
        Citizen science
        <span>Collaborative approach that involves members of the public in scientific research</span>
    </option>
    <option value="earthObservation">
        Earth observation
        <span>Research which uses remotely sensed observations from satellites, aircraft, drones, or similar platforms to study environmental processes and change</span>
    </option>
    <option value="environmentalMonitoring">
        Environmental monitoring scheme
        <span>Environmental monitoring that coordinates standardised observations, measurements, or sample collection across multiple locations to generate evidence on environmental status and trends</span>
    </option>
    <option value="experimentalResearch">
        Experimental research
        <span>The testing of hypotheses through deliberate manipulation of variables under controlled conditions</span>
    </option>
    <option value="instrumentedNetwork">
        Instrumented network
        <span>Environmental monitoring that uses a distributed network of fixed or semi-fixed instruments, sensors, or automated platforms to collect observations continuously or at regular intervals over time</span>
    </option>
    <option value="instrumentedSite">
        Instrumented site
        <span>A single site that uses fixed or semi-fixed instruments, sensors, or automated platforms to collect observations continuously or at regular intervals over time</span>
    </option>
    <option value="modelling">
        Modelling
        <span>The development, application, or evaluation of conceptual, statistical, computational, or simulation models</span>
    </option>
    <option value="periodicSurvey">
        Periodic survey
        <span>Environmental monitoring that collects observations, measurements, or samples through repeated surveys conducted at defined intervals to assess status, distribution, or changewithin a population, geographic area, or environmental domain</span>
    </option>
</select>
`)
