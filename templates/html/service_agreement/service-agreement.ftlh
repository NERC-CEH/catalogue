<#import "../skeleton.ftlh" as skeleton>
<#import "../blocks.ftlh" as blocks>
<#import "../../functions.ftlh" as func>

<@skeleton.master title=title catalogue=catalogues.defaultCatalogue()>
    <#if isHistorical()>
        <#assign mdclass="historical">
    <#else>
        <#assign mdclass="">
    </#if>

    <div id="metadata" class="metadata serviceAgreement ${mdclass}">
        <div class="container" role="main">

          <div class="title mt-3 d-flex flex-nowrap align-content-start">
              <div class="eidcLogo me-3">
                <img src="/static/img/cataloguelogo/UKCEH_EIDC_black.png">
              </div>
              <div class="flex-grow-1">
                <h1>
                  EIDC Service Agreement for ${title!"NOT PROVIDED"}
                </h1>
                <div class="saStatus saStatus-${getStateTitle()?lower_case}">${getStateTitle()?upper_case}</div>
              </div>
          </div>

          <div class="text-end d-print-none" id="adminPanel" role="toolbar">
            <div class="d-print-none adminToolbar" role="toolbar">
                <#if state == "agreed">
                    <div class="btn-group btn-group-sm">
                        <button type="button" class="btn btn-outline-secondary btn-wide" onClick="window.print()">Print</button>
                    </div>
                </#if>
                <#if !isHistorical()>
                    <#assign canChangeState = true>
                    <#if serviceAgreementQuality??>
                        <#assign
                            SA_checks = serviceAgreementQuality.check(id)
                            problems = SA_checks.getProblems()
                            errors = SA_checks.getErrorList()
                        >
                        <#if errors?? && errors?has_content>
                            <#assign canChangeState = false>
                        </#if>
                    </#if>
                    <#if getState() != "draft">
                        <#assign canChangeState = true>
                    </#if>
                    <#if permission.userCanEditServiceAgreement(id)>
                        <div class="btn-group btn-group-sm">
                            <button type="button" class="btn btn-outline-secondary edit-control btn-wide" data-document-type="service-agreement">Edit</button>
                            <button type="button" class="btn btn-outline-secondary dropdown-toggle" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false" >
                              <span class="caret"></span>
                              <span class="visually-hidden">Toggle Dropdown</span>
                            </button>
                          <ul class="dropdown-menu dropdown-menu-end">
                            <li>
                              <a class="dropdown-item" href="/service-agreement/${id}/permission">
                                <i class="fa-solid fa-users"></i>
                                Permissions
                              </a>
                            </li>
                          </ul>
                        </div>
                        <#list getModelLinks() as link>
                            <#if link.rel == 'history'>
                                <a href="${link.href}" class="btn btn-sa btn-outline-secondary btn-wide btn-sm">${link.title}</a>
                            </#if>
                        </#list>
                    </#if>
                    <#if canChangeState>
                        <#list transitions as transition>
                            <form method="post" action="/service-agreement/${id}/form-publication/${transition.id}">
                                <p><button type="submit" class="btn btn-sa btn-sa-submit btn-wide btn-sm" title="${transition.helpText}">${transition.title}</button></p>
                            </form>
                        </#list>
                    </#if>
                <#elseif  isHistorical()>
                    <#list getModelLinks() as link>
                        <#if link.title == 'History'>
                            <a href="${link.href}" class="btn btn-sa btn-sa-history btn-outline-secondary btn-wide btn-sm">${link.title}</a>
                        </#if>
                    </#list>
                </#if>
            </div>
          </div>

          <#if permission.userCanEditServiceAgreement(id) && !isHistorical()>
              <#include "_serviceAgreementQualityReport.ftlh">
          </#if>

          <#if isHistorical()>
              <h1 class="text-red">Historic version<br><small><strong>IMPORTANT</strong> This is a historic version of this Service Agreement</small></h1>
          </#if>

          <@showTerms />

          <div class="contactDetails">
              <div class="row key-value">
                  <div class="key">Deposit reference</div>
                  <div class="value"><span>${depositReference!"NOT PROVIDED"}</span></div>
              </div>
              <#if depositorName?? && depositorName!=''>
                  <div class="row key-value">
                      <div class="key">Depositor</div>
                      <div class="value">
                          ${depositorName}
                          <#if depositorContactDetails!=''><span>(${depositorContactDetails})</span></#if>
                      </div>
                  </div>
              </#if>
              <#if eidcName?? && eidcName!=''>
                  <div class="row key-value">
                      <div class="key">For the EIDC</div>
                      <div class="value">
                          ${eidcName}
                          <#if eidcContactDetails!=''><span>(${eidcContactDetails})</span></#if>
                      </div>
                  </div>
              </#if>
          </div>

          <section class="section section--1">
              <h2>Data identification and citation</h2>
              <div class="card text-bg-danger mb-3">
                  <div class="card-body">
                  <i class="fa-solid fa-triangle-exclamation" ></i>
                  PLEASE NOTE: ONCE A DOI HAS BEEN ISSUED, THE INFORMATION PROVIDED IN THIS SECTION CANNOT BE CHANGED
                  </div>
              </div>
              <h4 class="my-4 text-body fw-bold">Title of data resource: ${title}</h4>

              <div class="row key-value">
                  <div class="key">Does your title contain the location of the data resource?</div>
                  <div class="value">
                      <#if titleContainsLocation??>
                          ${titleContainsLocation?string('Yes', 'No')}
                      <#else>
                          <span class="text-danger">NOT PROVIDED</span>
                      </#if>
                  </div>
              </div>

              <#if titleLocationExplanation?? && titleLocationExplanation!=''>
                  <div class="row key-value">
                      <div class="key">If title does NOT contain location, state why.</div>
                      <div class="value">
                          <#list titleLocationExplanation?split("\n") as line>
                              ${line}<#sep><br></#sep>
                          </#list>
                      </div>
                  </div>
              </#if>

              <div class="row key-value">
                <div class="key">Does your title contain the date(s) of data collection or generation?</div>
                <div class="value">
                    <#if titleContainsDate??>
                        ${titleContainsDate?string('Yes', 'No')}
                    <#else>
                         <span class="text-danger">NOT PROVIDED</span>
                    </#if>
                </div>
              </div>

              <#if titleDateExplanation?? && titleDateExplanation!=''>
                  <div class="row key-value">
                      <div class="key">If title does NOT contain dates, state why.</div>
                      <div class="value">
                          <#list titleDateExplanation?split("\n") as line>
                              ${line}<#sep><br></#sep>
                          </#list>
                      </div>
                  </div>
              </#if>

              <div class="row key-value">
                <div class="key">Does your title contain any unexplained acronyms?</div>
                <div class="value">
                    <#if titleContainsAcronym??>
                        ${titleContainsAcronym?string('Yes', 'No')}
                    <#else>
                         <span class="text-danger">NOT PROVIDED</span>
                    </#if>
                </div>
              </div>

              <#if titleAcronymExplanation?? && titleAcronymExplanation!=''>
                  <div class="row key-value">
                      <div class="key">If title contains unexplained acronyms, state why.</div>
                      <div class="value">
                          <#list titleAcronymExplanation?split("\n") as line>
                              ${line}<#sep><br></#sep>
                          </#list>
                      </div>
                  </div>
              </#if>

              <div class="contacts mt-4">
                  <h3>Correspondence/contact details</h3>
                  <p>TEST INFO</p>

                  <#if contacts?has_content && contacts?size gt 0 >
                      <@displayContacts/>
                  <#else>
                  <div class="text-danger">NO CORRESPONDING CONTACTS LISTED</div>
                  </#if>
              </div>
              <div class="authors mt-4">
                  <h3>Authors</h3>
                  <p>This information will be used in discovery metadata for this dataset (the catalogue record).  <a href="https://eidc.ac.uk/policies/retentionPersonalData">See our policy on retention and use of personal data</a>.</p>

                  <#if authors?has_content && authors?size gt 0 >
                      <@displayAuthors/>
                  <#else>
                  <div class="text-danger">NO AUTHORS LISTED</div>
                  </#if>
              </div>
          </section>

          <section class="section section--3">
              <h2>Data and supporting documentation</h2>
              <p>Data and supporting documentation should not contain names, addresses or other personal information relating to 'identifiable natural persons' (<a href="#">see our policy on retention and use of personal data</a>).</p>

              <#if files?has_content && files?size gt 0 >
                  <#include "_files.ftlh">
              </#if>

              <#include "_fileGroups.ftlh">

              <@displayData "Number of files to be deposited" fileNumber/>

              <#if supportingDocs?has_content && supportingDocs?size gt 0 >
                  <div class="row key-value">
                      <div class="key">Supporting documents</div>
                      <div class="value">
                          <#list supportingDocs as doc>
                              <div class="supportingDoc">
                                  <div class="supportingDoc__content">
                                          <#list doc.content![] as kind>
                                            ${doc.contentTypeToText(kind)}
                                            <#sep><br></#sep>
                                          <#else>
                                            <span class="text-danger">missing</span>
                                          </#list>
                                  </div>
                                  <div class="supportingDoc__name">
                                      <#if doc.name?? && doc.format??>
                                        ${doc.name}.${doc.format}
                                      <#else>
                                        <span class="text-danger">missing</span>
                                      </#if>
                                  </div>
                              </div>
                          </#list>
                      </div>
                  </div>
              </#if>

              <#if dataCategory?has_content>
                  <@displayData "Data category" dataCategory.value/>
              </#if>

              <@displayData "Agreed transfer method for data and supporting documents" transferMethod/>

          </section>

          <section class="section section--6">
              <h2>Availability, access and licensing</h2>
              <div class="row key-value">
                  <div class="key">Availability</div>
                  <div class="value">
                      <#if availability??>
                          ${availability}
                      <#else>
                          <p>Data will be made publicly available as soon as possible</p>
                      </#if>
                  </div>
              </div>

              <@displayEndUserLicence/>
              <@displayOwnerOfIpr/>
              <@displayData "Use constraints" useConstraints/>
          </section>

          <#if otherInfo?? || supersededData?? || relatedDataHoldings?? || funding?has_content>
              <section class="section section--9">
                  <h2>Miscellaneous</h2>
                  <@displayData "Superseding dataset" supersededData/>
                  <@displayData "Related data" relatedDataHoldings/>
                  <@displayData "Other information" otherInfo/>
                  <@displayGrants/>
              </section>
          </#if>

          <#if description?has_content || lineage?has_content || allKeywords?has_content || topicCategories?? ||  inspireTheme?? || boundingBoxes??>
              <section class="section section--metadata">
                  <h2>Discovery metadata</h2>
                  <p><i>Information in this section will be used to create a record in the EIDC data catalogue.</i></p>
                  <@displayData "Description" description/>
                  <@displayData "Lineage" lineage/>
                  <@displayKeywords/>
                  <@displayArea/>
              </section>
          </#if>

        </div>
    </div>
</@skeleton.master>

<#-- Freemarker macros -->
<#macro showTerms>
  <div class="terms" id="termsBoilerplate">
      <p>This document sets out your rights and responsibilities as depositor and ours as the data distributor.</p>
      <p>As a depositor you must consent to this service agreement which establishes the terms and conditions of use of your data.</p>
      <p>This agreement authorises the EIDC to preserve and to distribute the data under the terms specified in this document. To do so, the EIDC
        will store the data and metadata. In order to improve discoverability and to enhance reuse, we may update and enrich metadata as required.
         We may, if necessary, duplicate and transform copies of the data to improve accessibility.</p>
      <p>All environmental data deposited into the EIDC are subject to the requirements of the NERC Data Policy.</p>
      <p>By depositing data, you confirm that the data is compliant with the provisions of UK data protection laws.</p>

      <div class="indent--1">
          <h3>Our responsibilities:</h3>
          <ul>
              <li>We will take every care to preserve the integrity of the data and protect it from loss or damage.</li>
              <li>We will make the data publicly available, subject to any conditions specified in this Agreement.</li>
              <li>Unless otherwise requested, we will issue a Digital Object Identifier (DOI) to facilitate the proper citation of the dataset. Such data will be kept in perpetuity. </li>
              <li>We will ask users of the data to agree to an end user licence.</li>
              <li>We require users of the data to acknowledge and cite sources when re-using data.</li>
              <li>We will only process personal information in connection with long-term archiving services, in accordance with our <a href="https://eidc.ac.uk/policies/privacy" target="_blank" rel="noopener noreferrer" >Privacy Notice</a></li>
          </ul>
          <h3>Your responsibilities:</h3>
          <ul>
              <li>You provide assurances that you are entitled to deposit the data resource in the EIDC and that the agreement of all parties who may have an interest in the resource has been obtained.</li>
              <li>You confirm that you have sufficient knowledge of the data resource to deposit it with the EIDC, being either a named author of the data resource, or with written confirmation from the lead author of the data resource of your suitability to act as depositor</li>
              <li>You confirm that this is the reference copy of the resource and that you will cite this resource including the NERC DOI it will be assigned in any subsequent publications</li>
              <li>You agree to supply sufficient supporting information (metadata) to enable discovery, management and reuse of the data. </li>
              <li>You ensure that in the case of research data with human subjects that consents collected are ethically and legally appropriate and sufficient to allow deposit of the resource.</li>
              <li>You agree to notify the EIDC promptly of any copyright, confidentiality, privacy, data protection, defamation or similar issues pertaining to the data.</li>
              <li>You guarantee that nothing in the resource or supporting information contravenes the UK data protection laws or any other UK law (e.g., the Wildlife and Countryside Act 1981).</li>
              <li>You agree to notify the EIDC if it is subsequently found that the data resource is no longer fit for purpose (e.g. if errors are found in the dataset).</li>
          </ul>

          <#if policyExceptions?? || otherPoliciesOrLegislation??>
              <h3>Exceptions to the general policy are listed below:</h3>
              <ul>
                <#if policyExceptions??><li>${policyExceptions}</li></#if>
                <#if otherPoliciesOrLegislation??><li>${otherPoliciesOrLegislation}</li></#if>
              </ul>
          </#if>
      </div>
  </div>
</#macro>

<#macro displayData key value=''>
    <#if value!=''>
    <div class="row key-value">
        <div class="key">${key}</div>
        <div class="value">
              <#list value?split("\n") as line>
                  ${line}<#sep><br></#sep>
              </#list>
        </div>
    </div>
    </#if>
</#macro>

<#macro displayContacts>
    <#list contacts>
        <ul>
            <li>For individuals, enter given name and family name. If the author is an institution, enter the name in the 'display name' field.
            <li>All Correspondence / contact details will be published in a public data catalogue and held in EIDC systems.</li>
        </ul>
        <div class="tbl tbl--collapse tbl--contacts">
            <table>
                <thead>
                    <tr>
                        <th>Name</th>
                        <th>Affiliation</th>
                        <th>Email address</th>
                        <th>ORCiD</th>
                    </tr>
                </thead>
                <tbody>
                <#items as contact>
                    <tr>
                        <td><#if contact.fullName?has_content >${contact.fullName}<#else><span class="text-danger">missing or incomplete</span></#if></td>
                        <td>
                          <#if contact.organisationName?has_content >
                            ${contact.organisationName}
                            <#if contact.organisationIdentifier?has_content >
                              <span title="Organisation has a valid RoR (${contact.organisationIdentifier})" class="fa-solid fa-xs fa-circle-check text-success"></span>
                            </#if>
                          <#else>
                            <span class="text-danger">missing</span>
                          </#if>
                          </td>
                        <td><#if contact.email?has_content>${contact.email}<#else><span class="text-danger">missing</span></#if></td>
                        <td>
                          <#if contact.nameIdentifier?has_content>
                              <#if contact.nameIdentifier?matches("^http(|s)://orcid.org/\\d{4}-\\d{4}-\\d{4}-\\d{3}(X|\\d)$")><i class="fa-brands fa-fw fa-orcid" aria-label="ORCiD" role="img"></i></#if>
                              ${contact.nameIdentifier}
                          <#else>
                            <small class="text-muted">Not provided</small>
                          </#if>
                        </td>
                    </tr>
                </#items>
                </tbody>
            </table>
        </div>
    </#list>
</#macro>

<#macro displayAuthors>
    <#list authors>
        <ul>
            <li>Authors are listed below in the order in which they will appear in the citation</li>
            <li>Details of the authors listed below will be published in a public data catalogue and held in EIDC systems. UK law requires us to inform all individuals that they are being proposed as an author. A current, valid email address (or phone number) for all living authors is therefore required.  Those without valid contact details are not eligible for authorship</li>
            <li>Please see our <a href="http://eidc.ac.uk/policies/privacy" target="_blank" rel="noopener noreferrer" >Privacy Notice</a> for further information</li>
            </ul>
        <div class="tbl tbl--collapse tbl--authors">
            <table>
                <thead>
                    <tr>
                        <th>Name</th>
                        <th>Affiliation</th>
                        <th>Email address</th>
                        <th>ORCiD</th>
                    </tr>
                </thead>
                <tbody>
                <#items as author>
                    <tr>
                        <td><#if author.fullName?has_content >${author.fullName}<#else><span class="text-danger">missing or incomplete</span></#if></td>
                        <td>
                          <#if author.organisationName?has_content >
                            ${author.organisationName}
                            <#if author.organisationIdentifier?has_content >
                              <span title="Organisation has a valid RoR (${author.organisationIdentifier})" class="fa-solid fa-xs fa-circle-check text-success"></span>
                            </#if>
                          <#else>
                            <span class="text-danger">missing</span>
                          </#if>
                          </td>
                        <td><#if author.email?has_content>${author.email}<#else><span class="text-danger">missing</span></#if></td>
                        <td>
                          <#if author.nameIdentifier?has_content>
                              <#if author.nameIdentifier?matches("^http(|s)://orcid.org/\\d{4}-\\d{4}-\\d{4}-\\d{3}(X|\\d)$")><i class="fa-brands fa-fw fa-orcid" aria-label="ORCiD" role="img"></i></#if>
                              ${author.nameIdentifier}
                          <#else>
                            <small class="text-muted">Not provided</small>
                          </#if>
                        </td>
                    </tr>
                </#items>
                </tbody>
            </table>
        </div>
    </#list>
</#macro>

<#macro displaySupportingDocuments>
    <div class="row key-value">
        <div class="key">Supporting documents</div>
        <div class="value">
            <#list supportingDocumentNames as name>
                ${name}<#sep><br></#sep>
            </#list>
        </div>
    </div>
</#macro>

<#macro displayEndUserLicence>
    <div class="row key-value">
        <div class="key">Licence</div>
        <div class="value">
            <#if endUserLicence?has_content && endUserLicence.code == 'license'>
                <#assign licenceText = endUserLicence.value?replace('is available','will be made available') >
                <#if endUserLicence.uri?has_content>
                    <a rel="license" href="${endUserLicence.uri}">${licenceText}</a>
                <#else>
                    ${licenceText}
                </#if>
            </#if>
        </div>
    </div>
</#macro>

<#macro displayOwnerOfIpr>
    <#if ownersOfIpr?has_content && ownersOfIpr?size gt 0 >
     <div class="row key-value">
        <div class="key">Owner<#if ownersOfIpr?size gt 1>s</#if> of IPR</div>
        <div class="value">
            <#list ownersOfIpr>
                <#items as owner>
                    <div class="contact">
                        <@func.displayContact owner false true true />
                    </div>
                </#items>
            </#list>
        </div>
    </div>
    </#if>
</#macro>

<#macro displayGrants>
    <#if funding?has_content && funding?size gt 0 >
     <div class="row key-value">
        <div class="key">Funding</div>
        <div class="value">
            <#list funding>
                <#items as grant>
                   <div>${grant.awardNumber} (${grant.funderName})</div>
                </#items>
            </#list>
        </div>
    </div>
    </#if>
</#macro>

<#macro displayKeywords>
    <div>
      <#include "../dataResource/_tags.ftlh">
    </div>
</#macro>

<#macro displayArea>
    <#if boundingBoxes??>
        <div class="row key-value">
            <div class="key">Area of study</div>
            <div class="key">
                <div id="studyarea-map" class="studyarea-map">
                    <#list boundingBoxes as extent>
                        <span content="${extent.bounds}" datatype="geoJson"/>
                    </#list>
                </div>
            </div>
        </div>
    </#if>
</#macro>
