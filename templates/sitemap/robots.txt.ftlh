User-agent: *
# Data files are large; crawlers should index the dataset landing pages, not download the data
Disallow: /datastore/

<#list catalogues as catalogue>
Sitemap: ${baseUri}/${catalogue}/sitemap.xml
</#list>
