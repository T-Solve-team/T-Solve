<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="robots" content="noindex">
    <title>T-Solve</title>
    <link href="${url.resourcesPath}/css/tsolve.css?v=2" rel="stylesheet" />
</head>
<body>
<header class="ts-header">
    <#-- The mark of the app shell (LogoMark). -->
    <svg class="ts-logo" viewBox="0 0 30 30" width="30" height="30" aria-hidden="true" xmlns="http://www.w3.org/2000/svg">
        <path class="ts-logo-t" d="M7 8.5h13M13.5 8.5V22"/>
        <path class="ts-logo-tick" d="m17.5 21 2.5 2.5 5-5.5"/>
    </svg>
    <span class="ts-product">T-Solve</span>
</header>
<main class="ts-split">
    <div class="ts-plate">
        <h1 class="ts-title"><#nested "header"></h1>
        <#-- Decorative line drawing: three plates of the manual, lifted apart. -->
        <svg class="ts-figure" viewBox="0 0 360 310" aria-hidden="true" xmlns="http://www.w3.org/2000/svg">
            <g transform="translate(0 136)"><path d="M180 10 340 80 180 150 20 80Z"/><path d="M20 80v16l160 70 160-70V80M180 150v16"/></g>
            <g transform="translate(0 68)"><path class="ts-tint" d="M180 10 340 80 180 150 20 80Z"/><path d="M20 80v16l160 70 160-70V80M180 150v16"/></g>
            <g><path d="M180 10 340 80 180 150 20 80Z"/><path d="M20 80v16l160 70 160-70V80M180 150v16"/></g>
            <path class="ts-accent" d="M112 74l72-31M140 88l72-31M168 101l44-19"/>
            <path class="ts-guide" d="M20 96v128M340 96v128"/>
        </svg>
    </div>
    <div class="ts-sheet">
        <div class="ts-action">
            <#nested "form">
        </div>
    </div>
</main>
</body>
</html>
</#macro>

<#-- One "Back to sign-in" link: the client's base URL, or the theme property when Keycloak does not know the client. -->
<#macro backLink>
    <#assign backUrl = ((client.baseUrl)!"")?has_content?then(client.baseUrl, properties.backToSignInUrl!"")>
    <#if backUrl?has_content>
        <p><a class="ts-link" href="${backUrl}">${msg("backToApplication")}</a></p>
    </#if>
</#macro>
