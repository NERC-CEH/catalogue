<#import "../skeleton.ftlh" as skeleton>
<#import "../adminToolbar.ftlh" as a>
<#import "../blocks.ftlh" as b>
<#import "../../functions.ftlh" as func>
<#import "../monitoring/monitoringBase.ftlh" as m>

<@skeleton.master title=title catalogue=catalogues.retrieve(metadata.catalogue) footer=true>
  <div id="metadata" class="metadata metadata-researchactivity ${metadata.state?lower_case} <#if operationalStatus??>status-${operationalStatus?lower_case}</#if>">
    <#if !type??>
    <#else>
      <section class="section section-grey">
        <div class="container">
          <@a.displayAdminToolbar />

          <hgroup>
            <#if title?? && title?has_content>
              <h1 class="my-4">
                
                <div class="fs-5">
                  <#if activityType??>
                    ${codes.lookup('activityType', activityType.value, 'value')!'Research activity'}
                  <#else>
                    Research activity
                  </#if>
                </div>
                
                <div>
                  <#if (metadata.state == 'draft' || metadata.state == 'pending') >
                    <div class="fs-6 badge bg-danger">${codes.lookup('publication.state', metadata.state)?upper_case!''}</div>
                  </#if>
                  ${title}  
                </div>

                <@m.alternativeTitles />
              </h1>
            </#if>
          </hgroup>

          <#if description?? && description?has_content>
            <div class="description">
              <div class="clearfix description-text">
                <@displayBrowseGraphic />
                <@b.linebreaksAndLinks description/>
              </div>
            </div>
          </#if>

        </div>
      </section>

      <section class="section">
        <div class="container">
          <#assign CombinedGeometriesOutput>
            <@researchActivityCombinedGeometries relCombinedGeometry />
          </#assign>

          <#if CombinedGeometriesOutput?has_content>
            <div class="displayFeatures">
              <div class="featureMap">${CombinedGeometriesOutput}</div>
              <div class="featureList">

                <@activeFacilities relUses  />
                <@pendingFacilities relUses  />
                <@inactiveFacilities relUses  />
              
              </div>
            </div>
          <#else>
            <#if boundingBox?? && boundingBox?has_content>
            <@m.keyValue "Bounding Box" >
              <@m.map boundingBox.bounds />
            </@m.keyValue>
            </#if>
          </#if>
        </div>
      </section>

      <section class="section">
        <div class="container">
          
          <@m.identifiers />

          <@displayOperatingPeriod />

          <#if environmentalDomain??>
            <@m.keyValue "Environmental domain" "">
              <#list environmentalDomain as ed>
                ${ed.value}<#sep>,
              </#list>
            </@m.keyValue>   
          </#if>

          <#if purposeOfCollection??>
            <@m.keyValue "Purpose of collection" "">
              <#list purposeOfCollection as p>
                ${p.value}<#sep>,
              </#list>
            </@m.keyValue>   
          </#if>

          <#if objectives??>
            <@m.keyValue "Objectives" "">
              ${objectives}
            </@m.keyValue>   
          </#if>

          <@displayContact contactPoints "Contact" />

          <@displayContact contributors "Contributor" />
          
          <@displayFunding />
          
          <@displayOutputs />
    
          <#if linksData?has_content>
            <@m.displayLinks linksData "Links to data"/>
          </#if>

          <#if linksOther?has_content>
            <@m.displayLinks linksOther "Other links"/>
          </#if>

          <div class="relationships">
            <#if !CombinedGeometriesOutput?has_content><@m.relationships relUses "Uses" /></#if>

            <@m.relationships  relSupersedes "Supersedes" />
            <@m.inverseRelationships  relSupersededBy "Superseded by"/>

            <@m.relationships relActivities "Activities set up for this programme" />

            <@m.inverseRelationships relParentResearchActivity "Parent research activities" />
            <@m.relationships relChildResearchActivity "Child research activities" />

            <@m.symmetricRelationships relRelated "Related" />
          </div>

          <#if permission.userCanEditRestrictedFields(metadata.catalogue)>
            <#include "../dataResource/_metadataqualityReport.ftlh">
          </#if>

        </div>
      </section>

    </#if>
  </div>
</@skeleton.master>

<#macro researchActivityCombinedGeometries relation>
  <#local combinedGeometry=relation />
  <#if combinedGeometry?has_content>
    <@m.map combinedGeometry />
  </#if>
</#macro>

<#macro activeFacilities data>
  <#local myData= data?filter(d -> d.availability != "Pending" )?filter(d -> d.availability != "Inactive" ) />
  
  <#if myData?has_content >
    <div>
      <div class="fw-bold border-bottom pb-1 mb-1"><i class="fa-solid fa-circle me-1" style="color:#0000DD;"></i> Facilities (${myData?size})</div>
      <@m.relationships myData "Uses"  />
    </div>
  </#if>
</#macro>

<#macro pendingFacilities data>
  <#local myData= data?filter(d -> d.availability == "Pending" )  />
  
  <#if myData?has_content >
    <div>
      <div class="fw-bold border-bottom pb-1 mb-1"><i class="fa-solid fa-circle me-1" style="color:#cc7a00;"></i> Pending facilities (${myData?size})</div>
      <@m.relationships myData "Uses"  />
    </div>
  </#if>
</#macro>

<#macro inactiveFacilities data>
  <#local myData= data?filter(d -> d.availability == "Inactive" )  />
  
  <#if myData?has_content >
    <div>
      <div class="fw-bold border-bottom pb-1 mb-1"><i class="fa-solid fa-circle me-1" style="color:#999;"></i> Inactive facilities (${myData?size})</div>
      <@m.relationships myData "Uses"  />
    </div>
  </#if>
</#macro>

<#macro displayBrowseGraphic>
  <#local images = []>

  <#if linksOther?? && linksOther?has_content>
    <#list linksOther?filter(l -> l.function=='browseGraphic')?filter(l -> l.url?lower_case?matches('.*\\.(png|jpg|jpeg)$')) as item>
      <#local images = images + [item]>
    </#list>
  </#if>

  <#if images?has_content>
    <img class="browseGraphic" src="${images?first.url!''}" alt="${images?first.name!'logo'}"/>
  </#if>
</#macro>

<#macro displayContact contact title="">
  <#if contact?? & contact?has_content>
    <h2>${title}<#if contact?size gt 1>s</#if></h2>

    <div class="contacts">
      <#list contact as c >
        <div class="contact mb-4">
        
            <#if c.fullName?has_content>
              <div>
                ${c.fullName}
                <#if c.nameIdentifier?has_content>
                  <a href="${c.nameIdentifier}" target="_blank" rel="noopener noreferrer">
                    <i class="fa-brands fa-orcid fa-lg" aria-label="ORCiD" role="img"></i>
                  </a>
                </#if>
              </div>
            </#if>

            <#if c.organisationName?has_content>
              <div>
                ${c.organisationName}
                <#if c.organisationIdentifier?has_content><@displayRor c.organisationIdentifier /></#if>
              </div>
            </#if>

            <#if c.email?has_content>
              <div><a href="mailto:${c.email}">${c.email}</a></div>
            </#if>
        </div>
      </#list>
    </div>
  </#if>
</#macro>

<#macro displayFunding>
  <#if funders?has_content>
    <div class="funding">
      <h2>Funding</h2>
      <#list funders as fund>
        <div class="funder mb-4">
          
          ${fund.organisationName} 
          <#if fund.organisationIdentifier?has_content><@displayRor fund.organisationIdentifier /></#if>
            
          <div class="awards">
            <#list fund.awards as award>
              <#-- The property is awardURI, not awardUri: a mismatched name here is
                    silently missing rather than an error, so the award disappears. -->
              <#local awardLabel = "">
              <#if award.awardTitle?has_content>
                <#local awardLabel = award.awardTitle>
                <#if award.awardNumber?has_content>
                  <#local awardLabel = awardLabel + ' (' + award.awardNumber + ')'>
                </#if>
              <#elseif award.awardNumber?has_content>
                <#local awardLabel = award.awardNumber>
              <#else>
                <#local awardLabel = award.awardURI>
              </#if>

              <#if awardLabel?has_content>
                <div class="award mb-1">
                  <#if award.awardURI?has_content>
                      <div>
                        <a href="${award.awardURI}" target="_blank" rel="noopener noreferrer">${awardLabel}</a>
                      </div>
                  <#else>
                      <div>${awardLabel}</div>
                  </#if>
                </div>
              </#if>
            </#list>
          </div>

        </div>
      </#list>
    </div>
  </#if>
</#macro>

<#macro displayOutputs>
  <#if relHasOutput?has_content>
      <h2>Outputs</h2>
      <div class="ukcehcards">
        <#list relHasOutput as item>
          <@card.card item.href item.publicationStatus item.availability item.associationType item.title/>
        </#list>
      </div>
  </#if>
</#macro>

<#macro displayOperatingPeriod>
  <#if operatingPeriod?has_content>
    <@m.keyValue "Operating period" "">
      <#list operatingPeriod>
        <#items as op>
          <@m.displayPeriod op /><#sep><br></#sep>
        </#items>
      </#list>
    </@m.keyValue>
  </#if>
</#macro>

<#macro displayRor ror>
  <a href="${ror}" target="_blank" rel="noopener noreferrer">
    <img src="/static/img/ror_16x16.png" alt="RoR icon" title="Research Organisation Identifier">
  </a>
</#macro>