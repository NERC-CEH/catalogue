<#import "../skeleton.ftlh" as skeleton>
<#-- criteria is the search this report was produced for (the defaults on first load), so the form shows it.
     novalidate: MetricsReportForm.js checks every field and shows each error under its field, the same way for all of them -->
<#assign c = criteria>
<#macro recordTypeCheckbox value id label>
  <div class="form-check">
    <input class="form-check-input" type="checkbox" value="${value}" id="${id}" name="recordType"<#if c.recordType?seq_contains(value)> checked</#if> aria-describedby="recordTypeFeedback">
    <label class="form-check-label" for="${id}">${label}</label>
  </div>
</#macro>
<#macro option value label current>
  <option value="${value}"<#if current == value> selected</#if>>${label}</option>
</#macro>

<@skeleton.master title="Metrics Report" catalogue=catalogues.defaultCatalogue()>
  <style>
    #metrics-report #docId:focus::placeholder { color: var(--bs-secondary-color); }
    /* While a search runs, the old results are dimmed so they are not mistaken for the new ones */
    #metrics-report #metrics-table[aria-busy="true"] { opacity: .5; transition: opacity .15s; }
    /* Only the table scrolls sideways on a narrow screen, not the paging controls around it */
    #metrics-results-container .dt-layout-table { overflow-x: auto; }
    #metrics-report .form-check-input,
    #metrics-report .form-check-label,
    #metrics-report .form-select { cursor: pointer; }
  </style>
  <div id="metrics-report" class="container">
    <h1 class="my-5">${catalogue?upper_case} downloads and views</h1>
    <form id="metrics-form" action="/${catalogue}/metrics" novalidate>
      <h2 class="m-3">Search criteria</h2>
      <div class="row p-3">
        <div class="col-md-6">
          <div class="form-floating">
            <input type="text" id="docId" name="docId" class="form-control" value="${c.docId!}"
                   placeholder="e.g. dcfc2081-f42c-4238-93dd-2ce64438b3ea"
                   aria-describedby="docIdFeedback" autocomplete="off" spellcheck="false"/>
            <label for="docId">Document ID</label>
            <div id="docIdFeedback" class="invalid-feedback"></div>
          </div>
        </div>
        <div class="col-md-6">
          <label>Type</label>
          <div class="ms-3 mt-1">
            <@recordTypeCheckbox value="dataset" id="recordTypeDataset" label="Dataset"/>
            <@recordTypeCheckbox value="nonGeographicDataset" id="recordTypeNonGeographic" label="Dataset (non geographic)"/>
            <@recordTypeCheckbox value="model" id="recordTypeModel" label="Model"/>
            <@recordTypeCheckbox value="software" id="recordTypeSoftware" label="Software"/>
            <div id="recordTypeFeedback" class="invalid-feedback"></div>
          </div>
        </div>
      </div>
      <div class="row p-3">
        <div class="col-md-6">
          <div class="form-floating">
            <#-- max has a 4-digit year, so the browser's date field does not take a 5- or 6-digit year -->
            <input type="date" id="startDate" name="startDate" class="form-control" value="${c.startDateValue}"
                   min="${c.minDateValue}" max="${c.maxDateValue}"
                   aria-describedby="startDateFeedback"/>
            <label for="startDate">From</label>
            <div id="startDateFeedback" class="invalid-feedback"></div>
          </div>
        </div>
        <div class="col-md-6">
          <div class="form-floating">
            <input type="date" id="endDate" name="endDate" class="form-control" value="${c.endDateValue}"
                   min="${c.minDateValue}" max="${c.maxDateValue}"
                   aria-describedby="endDateFeedback"/>
            <label for="endDate">To</label>
            <div id="endDateFeedback" class="invalid-feedback"></div>
          </div>
        </div>
      </div>
      <div class="row p-3">
        <div class="col-md-6">
          <div class="form-floating">
            <select id="orderBy" name="orderBy" class="form-select" aria-describedby="orderByFeedback">
              <@option value="docId" label="Document ID" current=c.orderBy!""/>
              <@option value="downloads" label="Downloads" current=c.orderBy!""/>
              <@option value="views" label="Views" current=c.orderBy!""/>
            </select>
            <label for="orderBy">Order By</label>
            <div id="orderByFeedback" class="invalid-feedback"></div>
          </div>
        </div>
        <div class="col-md-6">
          <div class="form-floating">
            <select id="ordering" name="ordering" class="form-select" aria-describedby="orderingFeedback">
              <@option value="ascending" label="Ascending" current=c.ordering!""/>
              <@option value="descending" label="Descending" current=c.ordering!""/>
            </select>
            <label for="ordering">Ordering</label>
            <div id="orderingFeedback" class="invalid-feedback"></div>
          </div>
        </div>
      </div>
      <div class="row p-3">
        <div class="col-md-6">
          <div class="form-floating">
            <input type="number" id="noOfRecords" name="noOfRecords" value="${c.noOfRecords?c}" class="form-control"
                   min="1" max="${maxReportLimit?c}" step="1" inputmode="numeric"
                   aria-describedby="noOfRecordsFeedback"/>
            <label for="noOfRecords">Number of documents to show (Maximum ${maxReportLimit?c})</label>
            <div id="noOfRecordsFeedback" class="invalid-feedback"></div>
          </div>
        </div>
      </div>
      <div class="row p-3">
        <div class="search-form d-grid gap-2 mx-auto col-md-3 col-sm-6 col-xs-12">
          <#-- MetricsReportForm.js shows the spinner and "Searching…" while a search runs -->
          <button type="submit" id="metrics-submit" class="btn btn-primary border-0">
            <span class="metrics-spinner spinner-border spinner-border-sm me-2 d-none" aria-hidden="true"></span>
            <span class="metrics-submit-label">Search</span>
          </button>
          <div id="metrics-status" class="visually-hidden" role="status" aria-live="polite"></div>
        </div>
      </div>
    </form>

    <div id="metrics-results-container" class="container my-3 mb-5">
      <h2 class="my-3">Results</h2>
      <table id="metrics-table" class="table table-bordered table-hover">
        <thead>
        <tr class="table-light">
          <th class="text-nowrap">Document ID</th>
          <th class="text-nowrap">Title</th>
          <th class="text-nowrap">Type</th>
          <th class="text-nowrap">Views</th>
          <th class="text-nowrap">Downloads</th>
        </tr>
        </thead>
        <tbody class="table-group-divider">
        <#list metricsReport![] as record>
          <tr>
            <td class="text-nowrap">${record["document"]}</td>
            <td>${record["docTitle"]}</td>
            <td class="text-nowrap">${record["recordType"]}</td>
            <td class="text-nowrap">${record["views"]}</td>
            <td class="text-nowrap">${record["downloads"]}</td>
          </tr>
        </#list>
        </tbody>
      </table>
    </div>
  </div>
</@skeleton.master>
