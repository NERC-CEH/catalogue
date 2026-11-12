
<#import "skeleton.ftlh" as skeleton>
<#import "../functions.ftlh" as func>
<#import "blocks.ftlh" as blocks>

<#assign
    catalogue = catalogues.retrieve(metadata.catalogue)

    MD_checks = metadataQuality.check(id)
    problems = MD_checks.getProblems()
    errors = MD_checks.getErrors()
    infos =  MD_checks.getInfo()
    warnings = MD_checks.getWarnings()
    errorList = MD_checks.getErrorList()
    infoList = MD_checks.getInfoList()
    warningList = MD_checks.getWarningList()
    totalIssues = errors + infos +  warnings
    metadataClass="warning"
>
<#assign apps=browsingApps>

<#if totalIssues?? && totalIssues gte 1>
  <#if errors gte 1 >
      <#assign metadataClass="danger">
  <#elseif warnings gte 1 >
      <#assign metadataClass="warning" >
  <#elseif infos gte 1 >
      <#assign metadataClass="primary">
  </#if>
</#if>

<#assign isLinkedDoc=false linkedClass="" >
<#if relSource?has_content && relSource?size gt 0>
  <#assign isLinkedDoc=true linkedClass="linked" >
</#if>

<#macro getLabel val array>
  <#list array as item>
    <#if item['value']==val>
      ${item['label']}
      <#break/>
    </#if>
  </#list>
</#macro>

<#assign headContent>
<link rel="alternate" type="text/turtle" href="${uri}?format=ttl"/>
<link rel="alternate" type="application/vnd.schemaorg.ld+json" href="${uri}?format=schema.org"/>
<#-- schema.org.ftl is plain .ftl, so record text inside it is not HTML-escaped. JSON has no <
     outside strings and \u003c in a string is the same character, so this keeps a </script> in
     record text from ending the element while leaving the JSON-LD unchanged -->
<#assign jsonLd><#include "../schema.org/schema.org.ftl"></#assign>
<script type="application/ld+json">
  ${jsonLd?markup_string?replace("<", "\\u003c")?no_esc}
</script>
</#assign>
<@skeleton.master title=title catalogue=catalogue canonical="${uri}" can_edit_restricted=permission.userCanEditRestrictedFields(metadata.catalogue) footer=true headContent=headContent>
  <div id="metadata" class="metadata ${metadata.state?lower_case} ${linkedClass}">
    <div class="container">
      <#if resourceType?has_content && resourceType.value !=''>
        <#assign recordType = func.recordTypeOrResourceType()>

          <#include "dataResource/_admin.ftlh">

          <#if availability = "Deleted">
            <#include "dataResource/_typeTombstone.ftlh">
          <#else>
              <#if resourceType.value == 'aggregate' || resourceType.value == 'collection'>
                <#include "dataResource/_typeAggregate.ftlh">
              <#else>
                <#include "dataResource/_typeDataset.ftlh">
              </#if>

              <#if permission.userCanEditRestrictedFields(metadata.catalogue) && metadata.catalogue == "eidc">
                <#include "dataResource/_metadataqualityReport.ftlh">
              </#if>
          </#if>

      <#else>
        <div class="alert alert-danger missingResourceType" id="metadata">
          <p class="clearfix"><i class="fa-solid fa-triangle-exclamation"></i> <b>WARNING: </b> resource type is missing from this record
          <a class="edit-control" data-document-type="${metadata.documentType}">Edit</a></p>
        </div>
      </#if>

    </div>
  </div>
</@skeleton.master>
