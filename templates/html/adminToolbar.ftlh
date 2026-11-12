<#macro displayAdminToolbar>
  <#if permission.userCanEdit(id)>

    <#assign
      MD_checks = metadataQuality.check(id)
      problems = MD_checks.getProblems()
      errors = MD_checks.getErrors()
      infos =  MD_checks.getInfo()
      warnings = MD_checks.getWarnings()
      totalIssues = errors + infos +  warnings
      metadataClass="warning"
    >

    <#if totalIssues?? && totalIssues gte 1>
      <#if errors gte 1 >
          <#assign metadataClass="danger">
      <#elseif warnings gte 1 >
          <#assign metadataClass="warning" >
      <#elseif infos gte 1 >
          <#assign metadataClass="primary">
      </#if>
    </#if>

    <div class="row d-print-none" id="adminPanel">
      <div class="d-flex gap-2 justify-content-end flex-wrap adminToolbar" role="toolbar">
        <@editButton />
        <#nested />
      </div>
    </div>

    </#if>
</#macro>

<#macro editButton>
  <div class="btn-group btn-group-sm position-relative">
    <button type="button" class="btn btn-outline-secondary btn-wide edit-control" data-document-type="${metadata.documentType}">
      Edit
      <#if totalIssues gte 1>
        <span class="position-absolute top-0 start-0 translate-middle badge rounded-pill bg-${metadataClass}"
        data-bs-toggle="tooltip" data-bs-placement="right" title="Metadata issues">
          ${totalIssues}
          <span class="visually-hidden">Metadata issues</span>
        </span>
      </#if>
    </button>
    <button type="button" class="btn btn-outline-secondary dropdown-toggle" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false" >
      <span class="caret"></span>
      <span class="visually-hidden">Toggle Dropdown</span>
    </button>
    <ul class="dropdown-menu dropdown-menu-end">
      <#if totalIssues gte 1>
        <@menuLink "#segment-metadataQuality">
          <span class="badge rounded-pill bg-${metadataClass}">${totalIssues}</span>
          <span class="text-${metadataClass}">metadata issue<#if totalIssues gt 1>s</#if></span>
        </@menuLink>
        <li class="dropdown-divider"></li>
      </#if>

      <@menuLink "/documents/${id}/permission">Permissions</@menuLink>
      <@menuLink "/documents/${id}/publication">Publication status</@menuLink>

      <li class="dropdown-divider"></li>
      <span class="catalogue-control">
        <@menuLink "/documents/${id}/catalogue">Move to a different catalogue</@menuLink>
      </span>
      <span class="catalogue-view-control">
          <@menuLink "/documents/${id}/catalogue-view">Manage secondary catalogues</@menuLink>
      </span>
    </ul>
  </div>
</#macro>

<#macro menuLink link target="_self">
  <li><a class="dropdown-item" href="${link}" target="${target}" rel="noopener noreferrer">
     <#nested>
  </a></li>
</#macro>