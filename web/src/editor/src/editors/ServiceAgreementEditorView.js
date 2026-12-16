import _ from 'underscore'
import Backbone from 'backbone'
import {
  AuthorView, ServiceAgreementContactView, CategoryView, EndUserLicenceView,
  FileGroupView, FileView, FundingView, KeywordThemeView, KeywordVocabularyView,
  ParentView,
  PredefinedParentView, RightsHolderView,
  RadioView, SingleObjectView, SupportingDocView,
  TextareaView,
  TextOnlyView, TopicCategoryView
} from '../views'
import { EditorView, InputView } from '../index'
import { Author, Funding, KeywordTheme, RightsHolder, SupportingDoc, TopicCategory } from '../models'
import { BoundingBox, BoundingBoxView } from '../geometryMap'
import { predefinedFormats } from '../formats'

const CHECKED = '<p><span class="badge text-bg-primary">Checked against uploads</span></p>'

// Frames files and file groups, which the upload page checks, apart from the naming convention, which only describes
// files. The class is added after construction because a className option would reach every row of a ParentView.
const framed = (view, checked) => {
  view.$el.addClass(checked ? 'component--files-checked' : 'component--files-described')
  return view
}

export default EditorView.extend({

  initialize () {
    this.sections = [{
      label: 'General',
      title: '',
      views: [
        new TextOnlyView({
          model: this.model,
          text: "<h1>EIDC service agreement</h1><p>For more information/guidance about this document see <a href='https://eidc.ac.uk/support/agreement' target='_blank' rel='noopener noreferrer'>https://eidc.ac.uk/deposit/agreement</a></p><p class='requiredInfo'>Required fields are indicated by *</p><p>If you have any questions or difficulties, please contact <a href=\"mailto:info@eidc.ac.uk\">info@eidc.ac.uk</a> quoting the Deposit Reference below  </p>"
        }),

        new InputView({
          model: this.model,
          modelAttribute: 'depositReference',
          label: 'Deposit Reference',
          required: true
        }),

        new InputView({
          model: this.model,
          modelAttribute: 'depositorName',
          label: 'Depositor Name',
          required: true
        }),

        new TextOnlyView({
          model: this.model,
          text: 'Please provide a current email address.'
        }),

        new InputView({
          model: this.model,
          modelAttribute: 'depositorContactDetails',
          label: "Depositor's email",
          required: true
        }),

        new InputView({
          model: this.model,
          modelAttribute: 'eidcName',
          label: 'EIDC contact name',
          required: true
        }),

        new TextOnlyView({
          model: this.model,
          text: `\
<h3>Data identification and citation</h3>
<p><strong>PLEASE NOTE: once the dataset is published, the title and authors cannot be changed</strong><p>\
`
        }),

        new TextOnlyView({
          model: this.model,
          labels: 'title',
          label: 'Title',
          text: `<p>Provide a brief title that best describes the data resource, <strong>not</strong> the project or activity from which the data were derived. Include references to the subject, spatial and temporal aspects of the data resource, if applicable. <a href='https://eidc.ac.uk/deposit/metadata/guidance' target='_blank' rel='noopener noreferrer' >Further guidance is available on our website</a>.</p>
`,
          required: true
        }),

        new InputView({
          model: this.model,
          modelAttribute: 'title',
          required: true
        }),

        new RadioView({
          model: this.model,
          className: 'component component--subquestion component--subquestion-start',
          label: 'Location',
          text: 'Does your title contain the location of the data resource?',
          modelAttribute: 'titleContainsLocation'
        }),

        new TextOnlyView({
          model: this.model,
          labels: 'titleLocationExplanation',
          className: 'component component--textonly component--subquestion',
          text: 'If title does NOT contain location, state why'
        }),

        new TextareaView({
          model: this.model,
          className: 'component component--subquestion component--subquestion-end',
          modelAttribute: 'titleLocationExplanation'
        }),

        new RadioView({
          model: this.model,
          className: 'component component--subquestion component--subquestion-start',
          label: 'Dates',
          text: 'Does your title contain the date(s) of data collection or generation?<br>Dates are important where observations are date/time/seasonally-dependent or where observations are known to change over time (e.g. climate data, soil chemistry, spp occurrence, river flow). They may not always be necessary in lab/experimental data (e.g. animal behaviour experiments)',
          modelAttribute: 'titleContainsDate'
        }),

        new TextOnlyView({
          model: this.model,
          labels: 'titleDateExplanation',
          className: 'component component--textonly component--subquestion',
          text: 'If title does NOT contain dates, state why'
        }),

        new TextareaView({
          model: this.model,
          className: 'component component--subquestion component--subquestion-end',
          modelAttribute: 'titleDateExplanation'
        }),

        new RadioView({
          model: this.model,
          className: 'component component--subquestion component--subquestion-start',
          label: 'Acronyms',
          text: 'Does your title contain any unexplained acronyms?',
          modelAttribute: 'titleContainsAcronym'
        }),

        new TextOnlyView({
          model: this.model,
          labels: 'titleAcronymExplanation',
          className: 'component component--textonly component--subquestion',
          text: 'If title contains unexplained acronyms, state why'
        }),

        new TextareaView({
          model: this.model,
          className: 'component component--subquestion component--subquestion-end',
          modelAttribute: 'titleAcronymExplanation'
        }),

        new TextOnlyView({
          model: this.model,
          label: 'Correspondence/contact details',
          text: `<p>For individuals, enter given name and family name. If the author is an institution, enter the name in the 'display name' field.</p>
                 <p>All Correspondence / contact details will be published in a public data catalogue and held in EIDC systems.</p>`,
          required: true
        }),

        new ParentView({
          model: this.model,
          ModelType: Author,
          modelAttribute: 'contacts',
          ObjectInputView: ServiceAgreementContactView,
          multiline: true
        }),

        new TextOnlyView({
          model: this.model,
          label: 'Authors',
          text: `<p>List authors of the dataset below in the order in which they will appear in the citation.</p>
<p>For individuals, enter given name and family name. If the author is an institution, enter the name in the 'display name' field.</p>\
<p>Authors' details will be published in a public data catalogue and held in EIDC systems.  UK law requires us to inform all individuals listed that they are being proposed as an author.  We therefore require a current, valid email address for all living authors.  Those without valid contact details are not eligible for authorship.  Please see our <a href='http://eidc.ceh.ac.uk/policies/privacy' target='_blank' rel='noopener noreferrer'>Privacy Notice</a> for further information</p>\
`,
          required: true
        }),

        new ParentView({
          model: this.model,
          ModelType: Author,
          modelAttribute: 'authors',
          ObjectInputView: AuthorView,
          multiline: true
        })
      ]
    },
    {
      label: 'The Data',
      title: 'The Data',
      views: [

        new TextOnlyView({
          model: this.model,
          labels: 'policyExceptions',
          label: 'Data retention',
          text: `<p>The EIDC's policy is to assign a DOI to all deposited data; such data will be kept in perpetuity.  If a DOI is not required or there are any other exceptions to this policy, please state them below.</p>
`
        }),

        new TextareaView({
          model: this.model,
          modelAttribute: 'policyExceptions'
        }),

        new TextOnlyView({
          model: this.model,
          text: `<p>This is the total number of <strong>data</strong> files being provided</p>
`
        }),

        new InputView({
          model: this.model,
          modelAttribute: 'fileNumber',
          label: 'Number of files to be deposited',
          required: true
        }),

        framed(new TextOnlyView({
          model: this.model,
          label: 'Files',
          text: `${CHECKED}\
<p>Give each file's path within the deposit, including any folders, e.g. <code>site1/2024.csv</code>. Paths must not include spaces or special characters other than hyphens, underscores and full stops.</p>
<p>Give each file's size like <code>32 MB</code> or <code>0.4 GB</code>; a number on its own is a size in bytes.</p>
<p>If there are too many files to list separately, describe them as groups below instead.</p>
<p>Files uploaded through the catalogue are stored with names in lower case and hyphens in place of spaces, and the upload page compares uploaded names with this list ignoring case and treating spaces as hyphens. A zip file's contents are unpacked into a folder named after the zip: <code>data.zip</code> containing <code>site1/x.csv</code> is stored as <code>data/site1/x.csv</code>, so give paths that include that folder.</p>\
`
        }), true),

        framed(new PredefinedParentView({
          model: this.model,
          modelAttribute: 'files',
          ObjectInputView: FileView,
          predefined: predefinedFormats(e => ({ format: e.name, formatType: e.type })),
          multiline: true
        }), true),

        framed(new TextOnlyView({
          model: this.model,
          label: 'File groups',
          text: `${CHECKED}\
<p>Describe files not listed above by a pattern, with the number of files it covers. In a pattern, <code>*</code> stands for any run of characters within a file or folder name and <code>?</code> for any single character; use <code>/</code> to separate folders. Give the size of each file, like <code>32 MB</code>, or a range such as <code>2-2.5 MB</code> when the files differ, and the total size of the group, like <code>443 MB</code>.</p>
<p>Example: pattern <code>CP_*_MInv_*Stats_*.csv</code>, 200 files, format csv, size of each file 2-2.5 MB, total size 443.1 MB. Here the first <code>*</code> is the region code, the second the determinand name and the third the date range, e.g. 20200101-20201231.</p>
<p>As with the files above, files uploaded through the catalogue are stored with names in lower case and hyphens in place of spaces, and the upload page compares uploaded names with these patterns ignoring case and treating spaces as hyphens. A zip file's contents are unpacked into a folder named after the zip (<code>data.zip</code> containing <code>site1/x.csv</code> becomes <code>data/site1/x.csv</code>), so include that folder in the pattern.</p>\
`
        }), true),

        framed(new ParentView({
          model: this.model,
          modelAttribute: 'fileGroups',
          ObjectInputView: FileGroupView,
          multiline: true
        }), true),

        framed(new TextOnlyView({
          model: this.model,
          labels: 'fileNamingConvention',
          label: 'Naming convention',
          text: `\
<p><span class="badge text-bg-secondary">Description only – not checked against uploads</span></p>
<p>Describe in your own words any files not given in Files or File groups above, for example by a naming convention or folder layout. Give the size, or a size range, of each file and the total size of the files described.</p>
<p>Example: 200 files CP_&lt;REGION&gt;_MInv_&lt;determinandLabel&gt;Stats_&lt;startDate-endDate&gt;.csv, where &lt;REGION&gt; is the region code, &lt;determinandLabel&gt; is the chemical determinand name and &lt;startDate-endDate&gt; is in the format YYYYMMDD-YYYYMMDD. Size range: 2-2.5 MB. Total size: 443.1 MB.</p>
<p>The upload page doesn't check uploads against this description, and while there is one, uploads not in Files or File groups aren't flagged and the total number of files isn't compared. Leave it empty if Files and File groups describe every file.</p>\
`
        }), false),

        framed(new TextareaView({
          model: this.model,
          modelAttribute: 'fileNamingConvention'
        }), false),

        new TextOnlyView({
          model: this.model,
          text: `\
<p>Data Transfer</p>
<p>Deposits containing individual files larger than 2 GB or with a high total number of files (e.g. >2000) are not suitable for uploading via our catalogue tool, please indicate a cloud method of transfer.</p>
\
`
        }),

        new InputView({
          model: this.model,
          modelAttribute: 'transferMethod',
          label: 'Transfer Method',
          placeholderAttribute: 'Click to select an option or type in your preferred method',
          listAttribute: `
<option value='Upload via EIDC catalogue (preferred)' />
<option value='Cloud transfer e.g. via OneDrive' />
`,
          required: true
        }),

        new TextOnlyView({
          model: this.model,
          label: 'Data Category',
          text: `<p>If the data are wholly or partly funded by NERC, the data must be categorised as either <strong>Environmental Data</strong> or <strong>Information Product</strong>.</p><p>Environmental data are '<i>individual items or records ... obtained by measurement, observation or modelling of the natural world. This includes data generated through complex systems, such as ... models, including the model code used to produce the data.</i>' </p><p>Information Products are '<i>created by adding a level of intellectual input that refines or adds value to data through interpretation and/or combination with other data</i>'.</p>
`,
          required: true
        }),

        new SingleObjectView({
          model: this.model,
          modelAttribute: 'dataCategory',
          ObjectInputView: CategoryView,
          required: true
        })
      ]
    },
    {
      label: 'Supporting documentation',
      title: 'Supporting documentation',
      views: [

        new TextOnlyView({
          model: this.model,
          label: 'Supporting documents',
          text: `<p>Please provide the title and file extension of document(s), ensuring names contain no special characters with the exception of hyphens or underscores, you will provide to enable re-use of the data (see <a href="https://eidc.ac.uk/deposit/supportingDocumentation">https://eidc.ac.uk/deposit/supportingDocumentation</a>).</p>
<p>Describe the content of the documentation to be supplied. All mandatory elements must be provided, but not necessarily in a single document.</p>
`,
          required: true
        }),

        new ParentView({
          model: this.model,
          ModelType: SupportingDoc,
          modelAttribute: 'supportingDocs',
          ObjectInputView: SupportingDocView,
          multiline: true
        })

      ]
    },
    {
      label: 'Availability, access and licensing',
      title: 'Availability, access and licensing',
      views: [

        new TextOnlyView({
          model: this.model,
          label: 'End user licence',
          text: `
<p>Please state under which licence the data will be made available. The vast majority of NERC-funded data are provided under the <a href='https://eidc.ac.uk/licences/ogl/plain' target='_blank' rel='noopener noreferrer'>Open Government Licence</a>. We recommend that you seek guidance from your institution and/or funding agency as to the appropriate licence.</p>
`,
          required: true
        }),

        new SingleObjectView({
          model: this.model,
          modelAttribute: 'endUserLicence',
          ObjectInputView: EndUserLicenceView
        }),

        new TextOnlyView({
          model: this.model,
          label: 'Owner of IPR',
          text: `\
<p>This is usually the organisation to which the grant is awarded but it is the responsibility of the data depositor to check what is specified in the grant/funding conditions. If no other organisation is specified, IPR should default to the funder.</p>
`
        }),

        new ParentView({
          model: this.model,
          ModelType: RightsHolder,
          modelAttribute: 'ownersOfIpr',
          ObjectInputView: RightsHolderView,
          multiline: true,
          required: true
        }),

        new TextOnlyView({
          model: this.model,
          labels: 'availability',
          label: 'Embargo',
          text: `\
<p>Depositors may request that access to the data be restricted for an agreed period (embargoed). Embargoes and embargo periods may be subject to funder requirements. For NERC-funded research, a reasonable embargo period is considered to be a maximum of two years <strong>from the end of data collection.</strong></p>
<p>If an embargo is required, please specify the date the data are to be made available.</p>
`
        }),

        new InputView({
          model: this.model,
          modelAttribute: 'availability',
          typeAttribute: 'date'
        }),

        new TextOnlyView({
          model: this.model,
          text: 'Please specify any additional constraints on use of the data resource required.'
        }),

        new TextareaView({
          model: this.model,
          modelAttribute: 'useConstraints',
          label: 'Additional Use Constraints'
        })
      ]
    },
    {
      label: 'Legislation & funding',
      title: 'Legislation & funding',
      views: [
        new TextOnlyView({
          model: this.model,
          labels: 'otherPoliciesOrLegislation',
          label: 'Other policies/legislation',
          text: `<p>All environmental data deposited into the EIDC are subject to the requirements of the <a href='https://nerc.ukri.org/research/sites/environmental-data-service-eds/policy/' target='_blank' rel='noopener noreferrer'>NERC Data Policy.</a></p>
<p>By depositing data, you confirm that the data is compliant with the provisions of UK data protection laws.</p>
<p>Data and supporting documentation should not contain names, addresses or other personal information relating to 'identifiable natural persons'.  Discovery metadata (the catalogue record) may contain names and contact details of the authors of this data (<a href='https://eidc.ac.uk/policies/retentionPersonalData' target='_blank' rel='noopener noreferrer'>see our policy on retention and use of personal data</a>).</p>
<p>If other policies or legislation apply, please specify below.</p>\
`
        }),

        new TextareaView({
          model: this.model,
          modelAttribute: 'otherPoliciesOrLegislation'
        }),

        new PredefinedParentView({
          model: this.model,
          modelAttribute: 'funding',
          ModelType: Funding,
          multiline: true,
          label: 'Grants/awards used to generate this resource',
          ObjectInputView: FundingView,
          predefined: {
            NERC: {
              funderName: 'Natural Environment Research Council',
              funderIdentifier: 'https://ror.org/02b5d8509'
            },
            BBSRC: {
              funderName: 'Biotechnology and Biological Sciences Research Council',
              funderIdentifier: 'https://ror.org/00cwqg982'
            },
            Defra: {
              funderName: 'Department for Environment Food and Rural Affairs',
              funderIdentifier: 'https://ror.org/00tnppw48'
            },
            EPSRC: {
              funderName: 'Engineering and Physical Sciences Research Council',
              funderIdentifier: 'https://ror.org/0439y7842'
            },
            ESRC: {
              funderName: 'Economic and Social Research Council',
              funderIdentifier: 'https://ror.org/03n0ht308'
            },
            'Innovate UK': {
              funderName: 'Innovate UK',
              funderIdentifier: 'https://ror.org/05ar5fy68'
            },
            MRC: {
              funderName: 'Medical Research Council',
              funderIdentifier: 'https://ror.org/03x94j517'
            },
            STFC: {
              funderName: 'Science and Technology Facilities Council',
              funderIdentifier: 'https://ror.org/057g20z61'
            }
          }
        })
      ]
    },
    {
      label: 'Miscellaneous',
      title: 'Miscellaneous',
      views: [

        new TextOnlyView({
          model: this.model,
          labels: 'supersededData',
          label: 'Superseding existing data',
          text: `
<p>Please note, superseding is only available where errors have been discovered in a datasets or a dataset is being extended with new data and the replacement duplicates the previous version entirely.</p>
<p>e.g. Metadata ID of the dataset to be replaced: 2e3bec6e-1e62-42d5-a221-016d0ad447d9. Reason for superseding the dataset: incorrectly calibrated instrument Or Addition of two more years’ data.</p>
`
        }),

        new TextareaView({
          model: this.model,
          modelAttribute: 'supersededData'
        }),

        new TextOnlyView({
          model: this.model,
          labels: 'relatedDataHoldings',
          label: 'Related data holdings',
          text: `
<p>Please identify any related data resources already curated by, or being deposited with, the EIDC that you wish to link your data resource to, and the nature of the relationship.
Details of relationships we can accommodate are available at: <a href='https://eidc.ac.uk/metadata/relationships' target='_blank' rel='noopener noreferrer'>eidc.ac.uk/metadata/relationships</a></p>
<p>e.g. Related data resource: 2e3bec6e-1e62-42d5-a221-016d0ad447d9. Relationship: uses.</p>
`
        }),

        new TextareaView({
          model: this.model,
          modelAttribute: 'relatedDataHoldings'
        }),

        new TextOnlyView({
          model: this.model,
          labels: 'otherInfo',
          label: 'Other info',
          text: `
<p>If there is any other information you wish to provide, please include it below.</p>
`
        }),

        new TextareaView({
          model: this.model,
          modelAttribute: 'otherInfo'
        })
      ]
    },
    {
      label: 'Keywords',
      title: 'Keywords',
      views: [
        new TextOnlyView({
          model: this.model,
          label: 'Science topic',
          text: 'These are broad categories that are used to populate the catalogue\'s topic search filter. Try to include at least one ',
          required: true
        }),
        new ParentView({
          model: this.model,
          ModelType: KeywordTheme,
          modelAttribute: 'keywordsTheme',
          ObjectInputView: KeywordThemeView,
          multiline: false
        }),
        new TextOnlyView({
          model: this.model,
          label: 'ISO 19115 topic categories',
          text: `<p>Please note these are very broad themes required by the ISO 19115 metadata standard and should not be confused with science topics. If its not clear which category your dataset fits into, please choose the closest or contact EIDC.</p>
<p>Multiple topic categories are allowed - please include all that are pertinent.  For example, "<i>Estimates of topsoil invertebrates</i>" = Biota <strong>and</strong> Environment <strong>and</strong> Geoscientific Information.</p>\
`,
          required: true
        }),
        new ParentView({
          model: this.model,
          ModelType: TopicCategory,
          modelAttribute: 'topicCategories',
          ObjectInputView: TopicCategoryView
        }),
        new TextOnlyView({
          model: this.model,
          label: 'Observed properties',
          text: 'Controlled keywords describing the observed properties/variables contained in this data resource.',
          required: true,
          className: 'd-none'
        }),
        new TextOnlyView({
          model: this.model,
          label: 'Places',
          text: `<p>Keywords describing geographic places pertinent to this resource.</p>
<p>For example, named countries/regions in which the research was conducted.</p>\
<p>Please note our currently supported vocabularies do not include geographic locations, therefore please use the plain text keyword field.</p>\
`,
          required: true,
          className: 'd-none'
        }),
        new ParentView({
          model: this.model,
          modelAttribute: 'keywordsPlace',
          ObjectInputView: KeywordVocabularyView,
          multiline: true,
          className: 'd-none'
        }),
        new TextOnlyView({
          model: this.model,
          label: 'Projects',
          text: 'Controlled keywords describing projects that fund/support the creation of this resource.',
          required: true,
          className: 'd-none'
        }),
        new ParentView({
          model: this.model,
          modelAttribute: 'keywordsProject',
          ObjectInputView: KeywordVocabularyView,
          multiline: true,
          className: 'd-none'
        }),
        new TextOnlyView({
          model: this.model,
          label: 'Instruments',
          text: 'Controlled keywords describing instruments/sensors used to generate this data.',
          required: true,
          className: 'd-none'
        }),
        new ParentView({
          model: this.model,
          modelAttribute: 'keywordsInstrument',
          ObjectInputView: KeywordVocabularyView,
          multiline: true,
          className: 'd-none'
        }),
        new TextOnlyView({
          model: this.model,
          label: 'Keywords',
          text: `<p>Words orphrases that will help users to find your data. These may be discipline-specific (e.g., 'hydrology', 'soil chemistry') but may also be geographical (e.g., 'Hampshire').
<p>Keywords can be added either as plain text or as controlled terms from a vocabulary.</p>
<p><strong>Adding plain text:</strong>  Simply type the keyword in the box labelled "keyword".</p>\
<p><strong>Adding controlled terms using the vocabulary lookup:</strong> We support lookup of terms from the vocabularies listed. Start typing in the search box (where it says “<i>Type here to search controlled vocabularies</i>”). If there is a match for your search, a list of candidate terms will be displayed. You can then click on the term you want to add.</p>\
<p><strong>Adding controlled terms without using the lookup:</strong> If you want to add a controlled term from a vocabulary that isn't included in the catalogue, add the keyword's uri and its label to the appropriate boxes.</p>\
`
        }),
        new ParentView({
          model: this.model,
          modelAttribute: 'keywordsOther',
          ObjectInputView: KeywordVocabularyView,
          vocabs: {
            eidc: ['envThes', 'gemet', 'cast']
          },
          multiline: true
        })
      ]
    },
    {
      label: 'Discovery metadata',
      title: 'Discovery metadata',
      views: [

        new TextOnlyView({
          model: this.model,
          labels: 'description',
          label: 'Description (min 100 characters)',
          text: `\
<p>Data resources deposited with the EIDC have an entry in the EIDC data catalogue, enabling users to find and access them. Please provide the following information to help complete the catalogue record. <a href='https://eidc.ac.uk/deposit/metadata/guidance' target='_blank' rel='noopener noreferrer' >Further guidance is available on our website</a>.</p>
<p><em>Please note, this information is not fixed and may be subject to change and improvement over time</em></p>
<p>The description should describe the data resource in question, NOT the project/activity which produced it.</p>
<p>The description is an 'executive summary' that allows the reader to determine the relevance and usefulness of the resource.  The text should be concise but contain sufficient detail to allow the reader to ascertain rapidly the scope and limitations of the resource.</p>
<p>Write in plain English; in other words, write complete sentences rather than fragments.  It is recommended that the abstract is organised using the "What, Where, When, How, Why, Who" structure.</p>\
`,
          required: true
        }),

        new TextareaView({
          model: this.model,
          modelAttribute: 'description',
          required: true
        }),

        new TextOnlyView({
          model: this.model,
          labels: 'lineage',
          label: 'Lineage',
          text: `\
<p>The lineage should describe how the data came into existence and the stages it has passed through before being provided to the data centre.</p>
<p>Briefly describe how the data were generated and any QA steps</p>\
<p><a href='https://eidc.ac.uk/deposit/metadata/guidance' target='_blank' rel='noopener noreferrer'>See further guidance</a></p>\
`,
          required: true
        }),
        new TextareaView({
          model: this.model,
          modelAttribute: 'lineage',
          required: true
        }),

        new TextOnlyView({
          model: this.model,
          label: 'Area of Study (if relevant)',
          text: `\
<p>Please click Add and select the appropriate option. Once selected, the area can be customized by providing latitude and longitude coordinates defining a bounding box that encompasses the location of study.</p>
<p>Clicking on the show/update map icon (little globe) will also allow you to manually draw a bounding box.</p>\
`
        }),

        new PredefinedParentView({
          model: this.model,
          modelAttribute: 'boundingBoxes',
          ModelType: BoundingBox,
          ObjectInputView: BoundingBoxView,
          multiline: true,
          predefined: {
            England: {
              northBoundLatitude: 55.812,
              eastBoundLongitude: 1.768,
              southBoundLatitude: 49.864,
              westBoundLongitude: -6.452
            },
            'Great Britain': {
              northBoundLatitude: 60.861,
              eastBoundLongitude: 1.768,
              southBoundLatitude: 49.864,
              westBoundLongitude: -8.648
            },
            'Northern Ireland': {
              northBoundLatitude: 55.313,
              eastBoundLongitude: -5.432,
              southBoundLatitude: 54.022,
              westBoundLongitude: -8.178
            },
            Scotland: {
              northBoundLatitude: 60.861,
              eastBoundLongitude: -0.728,
              southBoundLatitude: 54.634,
              westBoundLongitude: -8.648
            },
            'United Kingdom': {
              northBoundLatitude: 60.861,
              eastBoundLongitude: 1.768,
              southBoundLatitude: 49.864,
              westBoundLongitude: -8.648
            },
            Wales: {
              northBoundLatitude: 53.434,
              eastBoundLongitude: -2.654,
              southBoundLatitude: 51.375,
              westBoundLongitude: -5.473
            },
            World: {
              northBoundLatitude: 90.00,
              eastBoundLongitude: 180.00,
              southBoundLatitude: -90.00,
              westBoundLongitude: -180.00
            }
          }
        })
      ]
    }
    ]

    return EditorView.prototype.initialize.apply(this)
  },

  exit () {
    _.invoke(this.sections, 'remove')
    this.remove()

    if (Backbone.history.location.pathname === `/documents/${this.model.get('id')}`) {
      return Backbone.history.location.replace(`/service-agreement/${this.model.get('id')}`)
    } else {
      return Backbone.history.location.reload()
    }
  }
})
