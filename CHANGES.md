# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [3.252.0] - 2026-12-10

Semantic search (searching by meaning rather than exact words) is now easier to use: the search page explains what it does, the switch to turn it on sits beside that explanation, and pressing Enter runs the search (DRI-ONE-569). Opening semantic search without a search term no longer calls the AI service, so the page loads quickly and reliably (DRI-ONE-570). The usage metrics report page now loads its results in pages, starts with sensible default settings and shows clear messages when something goes wrong, instead of timing out on large reports (DRI-ONE-554). Contact names on record pages now line up correctly when a record lists several people in a group (DRI-ONE-559).

Behind the scenes, the nightly clean-up of the record store is now switched off unless an environment turns it on, and the store is checked after each clean-up, so the fault that took the catalogue offline in September would now be caught straight away (DRI-ONE-340). Two kinds of unusual browser request that caused server errors are now answered properly, and rejected requests are logged in more detail to make problems easier to trace.

## [3.251.2] - 2026-12-03

The service agreement editor has been simplified for depositors: the file groups section is hidden for now, and the help text for listing files and describing a naming convention has been rewritten in plainer language (DRI-ONE-561). Behind the scenes, automated security scans of the source code now run on a weekly schedule.

## [3.251.1] - 2026-11-30

The list of expected files on the Hubbub upload page has been temporarily hidden.

## [3.251.0] - 2026-11-30

This release ties service agreements much more closely to the data that depositors actually upload. Agreements can now list the expected files in groups, each with its agreed formats and sizes, and the Hubbub upload page shows those expected files and checks each upload against them (DRI-ONE-536, DRI-ONE-537). Depositors can try out a file name against a group's pattern before uploading (DRI-ONE-538). A naming convention can be written and edited again alongside the file groups (DRI-ONE-548), and formats and use constraints now carry over from the agreement onto the metadata record (DRI-ONE-535). Editors also get help finding and checking people's ORCID iDs, and the organisation look-up now shows where each organisation is based (DRI-ONE-534, DRI-ONE-417).

The catalogue's linked-data export now describes records far more fully, adding dates, links between related records, contact roles such as rights holders and distributors, map locations, spatial and temporal resolution, and standard vocabulary terms (DRI-ONE-503 to DRI-ONE-508, DRI-ONE-406). Point locations are now published with their latitude and longitude, with a deliberately blurred version where the exact location must stay private (DRI-ONE-542). Several access checks have been tightened: a record's data can only be opened once it has a DOI and data links (DRI-ONE-524), only editors can see who has permission on a record (DRI-ONE-411), error pages no longer reveal internal details (DRI-ONE-444, DRI-ONE-522), the usage report is now restricted and limited in size (DRI-ONE-243), and signing out works correctly through the login service. Behind the scenes, usage statistics have moved to a PostgreSQL database with monitoring and backups (DRI-ONE-234 to DRI-ONE-237, DRI-ONE-249), older web page libraries have been replaced, and security patches have been applied to the server software.

## [3.250.0] - 2026-11-03

The catalogue's linked-data export no longer publishes an incomplete picture just after the service restarts. It used to run before the catalogue had finished rebuilding its internal index of how records relate to one another, so the first export after each restart could leave out links between records. It now waits for that index to be ready, and the downloadable copy of each catalogue's data is only saved once the index is complete, so an incomplete version can't be served from the cache (DRI-ONE-408). Starting an export by hand from the maintenance page while the index is still rebuilding now shows a clear "not published" message instead of timing out.

## [3.249.0] - 2026-11-02

The data preview on dataset pages now covers far more file types. Alongside CSV, readers can now preview other delimited text files and Excel workbooks (DRI-ONE-499), and NetCDF files (a common format for gridded scientific data) now get a summary of their variables and dimensions (DRI-ONE-500). Safeguards stop unusually large or deliberately malformed files from overloading the server while it builds a preview. The preview now appears only on datasets that actually have previewable data files, so it no longer shows on records that hold documents alone.

Usage statistics are more accurate. Downloads and page views are now recorded against the visitor's real address rather than an internal network address (DRI-ONE-247), and counts still waiting to be saved are no longer lost when the server restarts (DRI-ONE-245).

## [3.248.0] - 2026-10-30

Monitoring programme pages now group their facilities into three lists: active, not yet in operation, and inactive. Each list shows a count, so readers can see at a glance what a programme is running now and what is still planned (DRI-ONE-491). Facilities, networks and activities that haven't started yet are marked "not yet in operation" with an amber notice, rather than looking either live or closed. A programme's map and facility list now also include facilities used by its sub-programmes, so a parent programme shows its full reach (DRI-ONE-497).

Dataset editors can now record when a resource was last updated, and which parts of it are being maintained, alongside how often it is updated (DRI-ONE-495). The quality checker now warns when a dataset or application has no update frequency. Behind the scenes, the one-off repair for the misdated usage figures has been removed now that its job is done (DRI-ONE-248), as has some temporary diagnostic logging (DRI-ONE-247).

## [3.247.0] - 2026-10-20

The Data Preview section on dataset record pages can now also show tabular data. For an openly downloadable dataset, it shows the first 50 rows of up to ten of its spreadsheet (CSV) files, next to the dataset's supporting documents, which can be read in place. Visitors can therefore check whether the columns, values and units suit their work before downloading anything. Larger datasets say how many more files the full download holds, and each table gives the file's size and a link to the existing download. The section now sits directly below the description. The preview reads only the start of each file, never shows data that isn't already openly downloadable, and limits how many documents it converts at once, so the record page stays fast. It is switched on in staging and ready to switch on in production.

The usage figures behind record views and downloads have been corrected (DRI-ONE-248). The counts recorded in the first hour after each restart were dated 1 January 1970, and the service can now repair those records.

## [3.246.0] - 2026-10-20

The public file-list and dataset-preview services, which other tools use to see a dataset's files, had been refusing every dataset since June's change to how access restrictions are recorded. They now recognise openly available datasets again, while still refusing ones that need registration or are restricted (DRI-ONE-489).

## [3.245.0] - 2026-10-20

Service and dataset record pages now have a "Data Preview" section that shows the record's web map layers (WMS) on an interactive map. Each map has its legend and a choice of basemap, a layer list beside it, and a collapsible "Use this map in your GIS" panel with ready-to-copy requests for desktop mapping software. Maps are drawn in British National Grid where that suits the area being viewed, with Ireland kept on a projection that fits it, and a map that fails to draw is clearly marked as unavailable. Datasets are now also linked to the services that publish them more reliably.

The SPARQL query page now works under the stricter browser security policy that was introduced in report-only mode in the last release, clearing the way to switch that policy on (DRI-ONE-454). Behind the scenes, the catalogue's own web address is now configurable and the local development setup serves map files correctly.

## [3.244.0] - 2026-10-16

This release is mostly about the website's pages themselves: how safe they are, how well they work and how quickly they load. On security, record data is now escaped wherever pages display it, so text typed into a record can no longer be run as code in a visitor's browser (DRI-ONE-454). File uploads are kept inside their own record's folder (DRI-ONE-453), and map pop-ups only link to ordinary web addresses. The site now also sends a Content-Security-Policy (a list of the places a page may load scripts and other content from) in "report-only" mode. For now it blocks nothing: it only records what it would have blocked, so the policy can be checked against real use before it is switched on (DRI-ONE-454).

A review of the front-end code found and fixed a long list of faults (DRI-ONE-455 to DRI-ONE-462). The upload page could lose a depositor's work, some editor fields did the wrong thing or nothing at all, some saves were blocked, and searches could be lost, repeated or fail without saying so. Every catalogue theme now meets the WCAG AA accessibility standard for colour contrast, and every form field is labelled. The search map now opens on its own tab, shows the results, can be resized and lets users drag out a search area. A search can be emailed with its results listed. The relationship picker explains each kind of relationship, only offers records from the same catalogue, and says why it has nothing to offer (DRI-ONE-441, DRI-ONE-465). Data type field names display again (DRI-ONE-472), and the EIDC Jira feedback button has been removed (DRI-ONE-477).

Pages should load faster: scripts and stylesheets are now split, compressed and cached by browsers between visits, all catalogues share one stylesheet, and the web font is served from our own site. Behind the scenes, the tools that build and test the front end have been replaced with modern ones, its libraries have been updated, and automated tests now cover much more of it, with a minimum coverage level that every change must meet.

## [3.243.0] - 2026-10-12

Editors can now link datasets to the monitoring facilities that produced them, and the relationship picker only offers records each kind of relationship can point to, shows which catalogue each result comes from, and only accepts records the editor is allowed to see (DRI-ONE-404, DRI-ONE-439). Draft or invalid links are kept off public pages. UKRI award numbers now link to their project on Gateway to Research (the UK research funders' grant database) (DRI-ONE-430). The Contributors section is back in the dataset editor (DRI-ONE-429). The Service Agreement form now asks follow-up questions about a dataset's title and flags missing explanations (DRI-ONE-212). A Service Agreement can be started before the depositor's email is known, but a blank email is caught before it is submitted (DRI-ONE-449).

Several faults have been fixed. Every third-party dataset page was showing an error, and saving a newly created Service Agreement failed (DRI-ONE-436, DRI-ONE-438). The editor has been tidied up so that every field label points at the right field, which also helps people using screen readers, and two editor field bugs were fixed along the way (DRI-ONE-451, DRI-ONE-452). Datasets without a geographic extent are now included in the linked-data export. Behind the scenes, the usage statistics (views and downloads) can now be stored in a proper database server instead of a single file, and production keeps the current file until the switch is made (DRI-ONE-234). The server logs are now more useful for diagnosing problems, and an unused search index has been removed.

## [3.242.0] - 2026-10-02

The catalogue's linked-data export now includes contributors and their roles, such as data curator, technician or principal investigator. Until now only authors could reach it, because the export never read the contributors list and still expected the way roles were recorded before August (DRI-ONE-405). Behind the scenes, the catalogue now signs in to its file-upload and keyword-suggestion services with personal access tokens, because the single sign-on gateway in front of them is withdrawing password logins. How to rotate those tokens is now documented.

## [3.241.0] - 2026-09-28

Terms from AGROVOC, the UN Food and Agriculture Organization's agricultural vocabulary, now appear in the catalogue's knowledge graph for the first time. AGROVOC's web addresses redirect in a way the catalogue rightly refuses to follow, so every term had come back empty. It now asks AGROVOC's own lookup service directly (DRI-ONE-414).

## [3.240.0] - 2026-09-28

The knowledge graph now records how organisations relate to each other, taken from the Research Organization Registry (ROR, a global directory of research organisations): parent and child organisations, related organisations, and predecessors and successors. For example, it can now say that BBSRC and NERC are both part of UKRI (DRI-ONE-413).

## [3.239.0] - 2026-09-28

Funders now have their names in the knowledge graph. Previously 43 of the catalogue's 61 funders appeared without one, because the catalogue never asked the Research Organization Registry about them (DRI-ONE-412).

## [3.238.0] - 2026-09-24

The catalogue's linked-data export now records which organisation each person belongs to the right way round. Until now it said, in effect, that each organisation was a member of the person, so outside tools that asked which people belong to an organisation got nothing back (DRI-ONE-401). Some details of a record are worked out by the catalogue itself, such as the links between monitoring programmes, networks and facilities and the combined map area drawn from them. These can no longer be overwritten by sending an edited record directly. Before this, a direct edit could even write back the precise position of a facility marked as confidential (DRI-ONE-146).

## [3.237.0] - 2026-09-21

Monitoring facilities marked as confidential now have their location coarsened to a grid square of about 10 km (0.1 degrees) when they are saved, rather than only being blurred in the visitor's browser. The precise position is never published, whichever way the record was edited or whatever shape its location takes. Previously an outline shape kept its exact boundary (DRI-ONE-369). Facility pages without a location no longer fail to load. On the public map, facilities now appear as clearly styled circular markers.

Search results can now be filtered by the monitoring networks and facilities a programme uses. The banner on the search page now announces that, from 5 October 2026, Personal Access Tokens replace usernames and passwords for data downloads and catalogue requests. The banner is shown on the EIDC catalogue only, until the end of October.

## [3.236.0] - 2026-09-14

Records can now carry their own download instructions, shown in a highlighted panel beside the download options rather than mixed in with the general conditions of use. The example commands for scripted downloads now cover curl as well as wget (DRI-ONE-389). Links that the catalogue generates for itself now start with the correct secure web address. Before, a misconfigured proxy (the server that passes visitors' requests on to the catalogue) could produce broken links (DRI-ONE-260). Behind the scenes, harmless font warnings raised while reading supporting documents have been silenced to keep the server logs readable.

## [3.235.0] - 2026-09-11

Visitors can now search the catalogue by meaning rather than by exact wording. A new search mode finds records whose subject matter matches what was asked for, even where none of the words typed appear in the record itself, using a language service hosted by Amazon to interpret both the question and the catalogue's contents (EMC-865). The usual filters work alongside it, so results can still be narrowed by topic, date or record type, and paging through them keeps the mode in place. Text held in supporting documents attached to a record is now read in as well, so a search can reach a dataset through the content of its accompanying documentation and not only through its summary.

A panel on the maintenance page reports how much of the catalogue has been prepared for this kind of search, giving administrators a way to confirm the work has completed. Several faults found while the feature was being finished have also been corrected: a search made by a visitor who is not signed in no longer fails, the search button now responds when the term has not been changed, and a search is no longer run when nothing has been entered.

## [3.234.0] - 2026-09-08

A single unreachable external record no longer holds back a whole set of collected descriptions. Previously one entity that consistently failed to respond kept everything gathered from that source from being published; such an entity is now set aside after repeated attempts so the rest of the set goes out as normal (GH dri-one#372). The maintenance page now shows how far each set has got and whether it has stopped making progress, which is the only practical way to see this without reading server logs.

Record descriptions held in memory to speed up page loads are now written out before the application shuts down, so a restart no longer discards them (GH dri-one#371).

## [3.233.0] - 2026-09-07

The catalogue now publishes what the outside world already knows about the things our records refer to. Where a record names a person, an organisation, a keyword, a cited paper, a grant, a place or a monitoring site, the catalogue collects the authoritative description of that thing from the body responsible for it — ORCID for researchers, ROR for institutions, Wikidata for subjects, and the environmental vocabulary services for keywords — and publishes it alongside our own data as a clearly labelled, separately citable set (GH dri-one#350). Each set is advertised in the catalogue's machine-readable description and listed in the query interface, so an external user can see what is on offer and where it came from. Contact email addresses are no longer published in the machine-readable output, and our own record text is no longer attached to researcher identifiers that belong to the people themselves (GH dri-one#348).

Because that collected material is refreshed on a schedule, care has been taken to make sure a bad refresh cannot degrade what is published: a set is held back entirely rather than published half-finished, and a set that has unexpectedly shrunk is rejected. Addresses supplied by external services are checked and corrected to the form each service actually publishes, covering the ENVTHES, eLTER and GeoNames vocabularies (GH dri-one#343, GH dri-one#353). Background housekeeping tasks now have their own capacity and are allowed to finish cleanly when the application shuts down (GH dri-one#345), and no longer run during automated testing (GH dri-one#356). The record quality check now accepts an email address recorded against an author.

## [3.232.0] - 2026-09-02

A rebuild of the search index could previously empty it. The rebuild cleared the index before reading the records, so if reading the store failed the catalogue was left with nothing to search — the cause of a recent production outage. The records are now read first, and the index is only replaced once there is something to replace it with.

Two smaller corrections to the machine-readable output: text containing a backslash no longer breaks the published data file, which had previously frozen the whole export, and Wikidata references are now written in the address form Wikidata itself uses (GH dri-one#343).

## [3.231.0] - 2026-08-28

Research activities can now be catalogued in their own right. A new record type describes a programme or project — its contact point, the awards that fund it, the outputs it produced and the datasets and facilities it relates to — with a dedicated editing form and a page that presents awards and outputs to visitors (DRI-ONE-284). Research activities also appear correctly in the machine-readable output, and records that relate to them show the relationship from both directions.

Alongside this, searching for records to relate to one another now includes datasets that have no geographic coverage, which had been silently excluded. Contributor roles written with hyphens are displayed as readable labels, funders derived from award information are no longer written into the record and keep the order they were entered in, and styling lost in an earlier editor change has been restored. The record quality check now also reports on the number of geographic bounding boxes a record carries.

## [3.230.0] - 2026-08-26

The machine-readable version of the catalogue now describes people, funding and equipment far more usefully. A person referred to on several records is published as a single identity rather than a separate anonymous entry each time, and the same is true of keywords and other repeated items, which means an external tool can now tell that two records share a contributor (GH dri-one#319, GH dri-one#320, GH dri-one#334). Grant and funder information entered on a record is published as a recognisable award (GH dri-one#324), the role each contributor played is now included (GH dri-one#323), and datasets state which monitoring facilities they made use of (GH dri-one#325) and which environmental properties they measured (GH dri-one#326). A keyword typed as plain text is matched to the controlled term of the same name where one exists (GH dri-one#321).

Several problems in that output have been fixed at the same time. Empty funding entries are no longer published (GH dri-one#322), licence references have been consolidated onto a single address each and links to withdrawn records have been removed (GH dri-one#327), and addresses supplied from outside are written in a consistent form (GH dri-one#318). Text saved with characters that had been mis-encoded twice — showing as unwanted symbols in place of accents and quotation marks — is now corrected as the record is saved (GH dri-one#328). Administrators can also trigger a refresh of the published data on demand rather than waiting for the next scheduled run (GH dri-one#330).

## [3.229.0] - 2026-08-24

Asking search to sort by something it does not recognise now produces a clear rejection rather than a server error, and the underlying search service's own error messages are no longer passed back to the user (GH dri-one#314). Diagnostic noise from the search service's monitoring library has been silenced so that its logs remain readable when something does go wrong (GH dri-one#315).

## [3.228.0] - 2026-08-20

Several long-standing annoyances in the record editor have been fixed. Adding a row to a list field such as keywords no longer writes an empty entry into the record before anything has been typed; those blank entries were being saved and then appeared on the published record as a stray comma in front of the first real keyword, or as a labelled row with no value at all (GH dri-one#297). Records that already carry such an entry now render correctly without needing to be re-edited.

Deleting a row from the middle of a list no longer corrupts the rows beneath it. The remaining rows were left out of step with the stored values, so a later edit could write into the wrong position — the form would show two entries while the record saved three, keeping the pre-edit value alongside the new one (GH dri-one#298). Six fields were affected, among them alternative titles and model inputs and outputs. An unused editor component has also been removed (GH dri-one#302).

## [3.227.0] - 2026-08-18

Search gains new ways to narrow results. The FDRI filters are now available on the all-catalogue search interface, and the UKCEH catalogue has an environmental domain filter (GH dri-one#149). Grouping terms that exist only to organise those filters are no longer offered when an editor picks keywords, so they cannot be attached to a record by mistake. Results can also now be filtered by keyword directly from the web address, which makes it possible to share a link to a pre-filtered set of results (DRI-ONE-276).

Monitoring Network records were failing with an error as soon as a monitoring site carrying a resource identifier was added to them; the outlines for those networks are now assembled correctly and the records display again (GH dri-one#279). The map service has been protected against oversized image requests, which had been exhausting its memory and forcing it to restart — fourteen times in production (GH dri-one#288). Smaller touches: pages now show a site icon in the browser tab, web addresses ending in a slash redirect to the correct page, and responses tell caches that the same address can return more than one format (GH dri-one#292, GH dri-one#293).

## [3.226.0] - 2026-08-17

The search index now recovers on its own when the search service is unavailable at start-up. A release can restart the catalogue before the search service is ready, and when that happened the index was left empty with nothing written to the logs, so the catalogue appeared to hold no records until somebody noticed and rebuilt it by hand — production sat in that state for fourteen minutes (GH dri-one#283). The application now retries until it can confirm the state of the index, and reports clearly what it found and what it rebuilt. Changelog entries for releases 3.222.0 to 3.225.0 were also added.

## [3.225.0] - 2026-08-17

Staff can once again save a record immediately after creating it. A record created and then edited on without leaving the editor was being rejected with an error, and the only way past it was to leave the editor without saving and go back in — which risked losing the work in progress. The same error affected link records on their very first save. Both now save normally (GH dri-one#282). No data was ever lost to this: the failed saves were refused rather than applied incorrectly.

## [3.224.0] - 2026-08-13

Depositors can now record the science area their submission belongs to on the deposit request form, and the confirmation page shown after a successful submission is now reliable — the reference number is carried in the web address rather than held in the browser session, which previously meant the confirmation could come up blank (DRI-ONE-267). Supporting this, the application no longer keeps per-visitor state on the server, so it behaves consistently when more than one copy is running behind the load balancer (DRI-ONE-271).

When linking one record to another, the search suggestions are now limited to record types that are valid for the relationship being created, and a record no longer appears in its own list of suggestions (EMC-893). The relationship editor's appearance has also been tidied.

## [3.223.0] - 2026-08-06

Deleting a record now also removes its accumulated view and download statistics, so figures for a deleted record no longer linger in usage reporting. Every deletion is written to an audit log recording who removed what and when. Behind the scenes, a gap in the build was closed so that changes to page templates are properly picked up by the automated tests, and changelog entries for releases 3.219.0 to 3.221.0 were added.

## [3.222.0] - 2026-08-05

Administrators holding the record-deletion role can now remove any record in the catalogue, including records whose stored content the application can no longer read and which previously had to be left in place. The deletion facility was reviewed before release and several issues were corrected: the protection that stops another website triggering actions on a signed-in user's behalf was not being applied on the alternative sign-in routes, record identifiers were not being safely escaped when displayed, a failure during deletion could pass unreported, and a sign-in cookie was being cleared when it should not have been. Deletion is now also restricted to the web interface rather than being callable as a general service.

## [3.221.0] - 2026-08-04

Record pages load substantially faster. Their view and download totals were being recalculated on every page view by scanning the entire usage-statistics database, which had grown past a gigabyte and is held on network storage; those totals are now looked up through an index and cached, taking the work off the page-rendering path entirely. A leftover template belonging to a record type withdrawn some time ago has also been removed.

## [3.220.0] - 2026-08-03

The metadata editor now prevents two people's changes from overwriting one another. Previously, if two editors opened the same record and saved in turn, the second save silently discarded the first person's work with no warning to either of them. The editor now recognises that the record has changed since it was opened, says so, and keeps the unsaved edits on screen so they can be reapplied rather than retyped. The same protection covers the catalogue, catalogue view and permission editors, and service agreements, and the public API gained matching support with worked examples in the documentation.

Records whose stored content the application can no longer read — left behind when a record type is withdrawn — can now be deleted instead of remaining stuck in place. Saving is also markedly quicker, because checking whether a record has changed no longer means working back through its entire revision history. This release additionally carries the two fixes previously issued as urgent patches (3.219.1 and 3.219.2), restores the access button on records that are only viewable as a map, corrects line styling on map layers, and includes the record identifier in conflict messages written to the logs so they can be traced to the record concerned.

## [3.219.2] - 2026-08-03

Urgent patch. Record pages were failing with an error whenever the usage-statistics database was locked by another process. Pages now render normally regardless of what else is using that database.

## [3.219.1] - 2026-08-03

Urgent patch. Records that are viewable as a map were returning a server error instead of displaying at all. Those records now open as expected.

## [3.219.0] - 2026-07-30

Datasets that are only available offline — supplied on request rather than downloaded directly — are now handled correctly when a user places an order for them (DRI-ONE-221). Checks against the list of permitted contact addresses are now case-insensitive, so records whose contact email was recorded with different capitalisation are no longer wrongly reported as invalid.

## [3.218.0] - 2026-07-30

A bug that caused manual changes to a record's resource type to silently revert after saving has been fixed (GH dri-one#214); a similar crash risk in citation-link rendering was also guarded against. The sitemap.xml file published for search engines has been corrected to meet XML formatting requirements and now includes a last-modified date for each entry (DRI-ONE-68). ORCID researcher identifiers are now indexed as exact values rather than being split into separate searchable words. Behind the scenes, cache performance statistics are now exposed via the monitoring endpoint, a misplaced configuration file was moved to its correct location, Docker image publishing was fixed to push only the tag just built rather than every tag in the local image store, and the underlying container tooling was upgraded.

## [3.217.0] - 2026-07-27

This release fixes a server error (HTTP 500) that occurred when viewing signpost records with no distributor contact specified, restoring normal page rendering for those records.

## [3.216.0] - 2026-07-24

Contact and distributor information on records has been substantially reworked: publisher, author, and distributor roles are now handled by a dedicated data structure rather than a single combined field, fixing several gaps including missing DataCite contributors, an omitted role in Citation File Format exports, and duplicate entries in role-based search filters (EMC-700). The record editor gained two small but useful additions — Parquet is now available as a predefined file format, and Principal Investigator has been added to the list of contact roles — and a bug causing the download button to appear on records with no actual download has been fixed. WMS map layers can now be styled with custom line thickness that increases as users zoom in, giving line-based geospatial layers a clearer appearance. The EnvThes vocabulary is now available for keyword selection, HTTPS redirects have been corrected to work with local developer setups, and dataset-monitoring relationship data has been moved into the core monitoring metadata model for consistency (EMC-892).

## [3.215.0] - 2026-07-13

This release improves the reliability of the underlying storage system: the scheduled clean-up of the Git-backed datastore can now be disabled or rescheduled to suit operational needs, permission checks have been sped up by routing them through the existing cache, and the whole caching layer has been migrated to a faster, more modern library. The record editor no longer shows a premature "Saved!" confirmation before the server has actually confirmed the save, and the user account menu in the navigation bar has been rebuilt to render natively, giving it a more consistent, modern look. Search results now correctly round map bounding-box coordinates and no longer carry redundant parameters in the page URL; dataset relationship information has also been relocated into the core metadata model for consistency (EMC-889). Behind the scenes, a major internal library upgrade (ukceh 2.0.0) was completed, noisy log output during search-index maintenance was fixed, and automated test coverage for the web interface was substantially expanded.

## [3.214.0] - 2026-07-01

This release delivers a noticeable speed-up to how individual record and dataset pages are generated. The system now prepares its internal data queries once and reuses them, instead of rebuilding them from scratch on every page view, and it keeps recently viewed records in fast memory for longer. Together these changes roughly halve the time taken to display a record page and reduce the load placed on the underlying storage system.

## [3.213.0] - 2026-07-01

JIRA integration has been restored to using personal access tokens for authentication, following a brief rollback to the older password-based method while a line-ending issue in the token was tracked down and fixed.

## [3.212.0] - 2026-06-30

JIRA integration was temporarily reverted to basic username/password authentication after the personal access token approach introduced in the previous release caused problems; this was a short-lived stopgap ahead of the fix in the next release.

## [3.211.0] - 2026-06-30

Records can now appear in more than one catalogue at once, giving publishers more flexibility in how datasets are organised and shared (EMC-112). When JIRA is unavailable, the upload page no longer fails with a server error — a branded, status-aware error page is now shown instead, and JIRA authentication has moved to a personal access token (EMC-881). Metadata records now load noticeably faster: individual record reads are cached to cut down on file-system round trips, and several related indexing bugs have been fixed, including stale search results after saving and a data type mismatch in the caching layer. The local development environment has also been improved, running containers as the host user and self-healing file permission issues automatically.

## [3.210.0] - 2026-06-24

Schema.org credit information is now published as a proper citation rather than plain text (DRI-ONE-98). Access limitations on records have been updated to reference the latest NERC vocabulary term (EMC-872), and a false-positive error that could block saving a record with an existing resource identifier has been fixed. Depositor permissions in service agreements are now handled consistently regardless of letter case (EMC-862). A change log has also been introduced to track releases going forward.

## [3.209.0] - 2026-06-17

This release makes catalogues discoverable by external data tools and search engines: each catalogue now publishes a machine-readable description of its contents, SPARQL endpoint, and vocabulary following the W3C VoID standard, and exposes this via OpenAPI documentation and HTML link headers (DRI-ONE-91). A fix corrects the MapServer connection path so geospatial map layers work correctly with the updated routing configuration.

Search filters for resource type and resource status have been corrected so results match what users expect from the legacy search interface — the record type and availability facets now translate values properly (EMC-869). A routine properties update has also been applied. Behind the scenes, the server infrastructure has been updated to Node.js 24 LTS with the latest container base images, and security patches have been applied.

## [3.208.0] - 2026-06-10

Grant and funding information is now included in the structured metadata published with each record, making funding provenance visible to search engines and data aggregators. Schema.org metadata has been moved to the HTML page head for better search engine compatibility, and the Open Government Licence reference has been corrected (DRI-ONE-72). The in-licensed catalogue, which was no longer in use, has been removed (EMC-861). MapServer has been upgraded to Camptocamp 8.0, which is required for the current map hosting infrastructure (EMC-394), and a project vocabulary has been added for keyword lookups (EMC-864).

## [3.207.0] - 2026-06-02

A maintenance announcement banner can now be displayed across the catalogue during planned upgrade windows. The default logging level in production has been set to warnings-only, significantly reducing log volume. The display of Statistical Variable records has been updated to use the PropertyValue format as required (EMC-593).

## [3.206.0] - 2026-05-19

GeoPackage file type is now supported in the map layer editor, enabling datasets published in this modern geospatial format to be configured correctly (EMC-853). A bug preventing colour styles from being saved in the catalogue editor has been fixed (EMC-840). The production server now runs as a non-root user, improving security. A sticky header flickering issue on mouse-wheel scroll has also been resolved.

## [3.205.0] - 2026-05-13

The OpenAPI documentation server URL is now derived from configuration rather than hard-coded, ensuring it is correct across all environments (EMC-852). RDF/Turtle identifier handling has been corrected, and a new endpoint allows catalogues to be exported to the linked data store on demand (EMC-842). Unhelpful "not found" and "permission denied" errors have been downgraded to warnings in the server logs to reduce alert noise.

## [3.204.0] - 2026-05-11

The search index has been extended with new field types to support more advanced querying (EMC-844). The linked data export has been improved and now logs more informative error messages when indexing fails (EMC-842, EMC-850). Error and diagnostic log messages have been made more descriptive across several services (EMC-846). A typo in a sort option label ("citatons" → "citations") has also been corrected.

## [3.203.0] - 2026-05-08

Search facet filters are now validated on input, returning a clear error rather than silently ignoring unrecognised filter values (EMC-845).

## [3.202.0] - 2026-05-07

This release delivers a significant infrastructure upgrade: Solr has been upgraded to version 10 (EMC-830) and Java to version 25. Full OpenAPI/Swagger documentation is now published for the REST API, making it easier for developers to integrate with the catalogue (EMC-834). Search has been improved with better tokenisation for partial-word matching. A timeout affecting the checksum CSV download for large datasets has been fixed by switching to paginated streaming (EMC-814). Several bugs have also been addressed, including a null pointer error in catalogue retrieval, a template rendering error (EMC-831), and a file identifier mismatch in machine-readable exports (EMC-789).

## [3.201.0] - 2026-04-23

Users can now search across all catalogues simultaneously using a new "all catalogues" option in the search interface. A data format field has been added to the search index so records can be filtered by file type (EMC-823). RDF metadata predicates for monitoring classes have been updated to align with Dublin Core and other international standards (EMC-806).

## [3.200.2] - 2026-04-14

A units-of-measure field has been added to the spatial resolution property in record editors, making data precision clearer to users (EMC-810). A download error affecting certain records has been fixed (EMC-816), along with a Turtle/RDF serialisation bug (EMC-792) and a schema error in some metadata records (EMC-800).

## [3.200.0] - 2026-03-19

Internal RDF relationship identifiers have been replaced with standard Dublin Core equivalents, improving interoperability with external linked data systems (EMC-802). Downloads are now supported for records from non-EIDC catalogues, extending this capability beyond the EIDC dataset collection.

## [3.199.0] - 2026-03-09

Users can now choose from multiple simultaneous download options for a dataset (EMC-798), and a new data availability field makes it clear when and how data can be accessed (EMC-785). The data previewer button now appears for dataset collections as well as individual datasets (EMC-777). Metadata dates are now included in the search index, improving sort and filter accuracy (EMC-790). Research Organisation Registry (ROR) identifier links are resolved correctly in the production environment (EMC-781). Several layout and display fixes have also been applied (EMC-778), along with a Croissant schema correction (EMC-796) and a fileset error fix (EMC-801).

## [3.198.0] - 2026-01-16

This is a substantial release. The EIDC brand has been refreshed with updated logos and styles (EMC-754), and old legacy branding has been removed (EMC-775). Users can now search for datasets by proximity to a location using a configurable buffer radius (EMC-733), and dataset collections now display a data preview button (EMC-762). A new endpoint provides a stable resource identifier for each record (EMC-744). The Croissant machine-readable metadata export now handles datasets with large numbers of files by grouping them intelligently rather than listing every file individually (EMC-756). The descriptive keywords field has been removed from records (EMC-759). Several fixes address small map polygons not appearing on page load (EMC-734) and a bug in map-viewable detection for certain records (EMC-764).

## [3.197.0] - 2025-11-26

Minor user interface improvements to the catalogue display (EMC-751).

## [3.196.0] - 2025-11-19

Production containers now run as a non-root user, improving the security posture of the deployed application (EMC-426). A bug that prevented data from being posted to the linked data store has been fixed (EMC-743). Two issues in the Croissant machine-readable metadata export have been corrected: whitespace in record identifiers and trailing commas in the schema output (EMC-741, EMC-742).

## [3.195.0] - 2025-11-12

Several user-facing improvements ship in this release. Data previewer links are now embedded directly in dataset pages, so users can preview tabular data without leaving the catalogue (EMC-692). A new search filter lets users find records changed within a specified time period (EMC-719), and a new Application record type has been added alongside existing dataset types (EMC-728). Superseded records are now excluded from public search results to reduce clutter (EMC-727). The Croissant machine-readable export has been improved for better schema conformity (EMC-726), and licence URLs have been updated to current addresses (EMC-738).

## [3.194.0] - 2025-10-14

Access to citizen science datasets has been improved: a new endpoint retrieves file information directly from the data storage service, making it easier to browse and download files associated with these datasets (EMC-716).

## [3.193.0] - 2025-10-13

Amazon Cognito is now supported as an authentication option, enabling organisations to log in to the catalogue using their existing cloud identity accounts (EMC-624). Search results layout and interface transitions have also been improved (EMC-715).

## [3.192.0] - 2025-10-09

Behind-the-scenes maintenance: server log verbosity has been reduced to avoid filling log storage with routine operational noise (EMC-714).

## [3.191.0] - 2025-10-06

The file upload page has been improved to handle larger numbers of files, with better sorting by status and file name and configurable display limits (EMC-704). A bug causing zip uploads created on macOS to fail — due to hidden system files automatically included by macOS — has been fixed (EMC-707).

## [3.190.0] - 2025-09-25

Two new features in this release: a site-wide announcement banner can now be displayed across the catalogue to communicate maintenance windows or important notices (EMC-705), and citation metadata is now automatically harvested from GitHub repositories that publish a CITATION.cff file, making software datasets easier to cite correctly (EMC-595).

## [3.189.0] - 2025-09-17

Metadata records can now include contributor roles, allowing data depositors to credit the full range of people involved in creating a dataset (EMC-697). A bug affecting the DataCite service — which supplies metadata to the international DOI registry — has been fixed to prevent errors when records have incomplete information (EMC-680).
