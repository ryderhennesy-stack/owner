package com.vbrowser.vpnclient.vpn

/**
 * Встроенный список рекламных и трекер-доменов для блокировки на уровне маршрутизации Xray.
 * Правило "domain:" блокирует сам домен и все его поддомены. Только чисто рекламные/сборщики
 * телеметрии — без доменов, которые ломают работу сайтов.
 */
object AdBlockList {

    const val VERSION = 1

    val DOMAINS: List<String> = listOf(
        // Google Ads / DoubleClick
        "domain:doubleclick.net", "domain:googlesyndication.com", "domain:googleadservices.com",
        "domain:googletagservices.com", "domain:google-analytics.com", "domain:googletagmanager.com",
        "domain:adservice.google.com", "domain:pagead2.googlesyndication.com",
        "domain:googleads.g.doubleclick.net", "domain:app-measurement.com", "domain:crashlytics.com",
        // Meta / Facebook
        "domain:an.facebook.com", "domain:connect.facebook.net", "domain:graph.facebook.com",
        "domain:facebook.net", "domain:atdmt.com", "domain:atlassbx.com",
        // Крупные рекламные сети
        "domain:adnxs.com", "domain:adsrvr.org", "domain:adform.net", "domain:adf.ly",
        "domain:adsystem.com", "domain:amazon-adsystem.com", "domain:criteo.com", "domain:criteo.net",
        "domain:taboola.com", "domain:outbrain.com", "domain:rubiconproject.com",
        "domain:openx.net", "domain:pubmatic.com", "domain:bidswitch.net", "domain:casalemedia.com",
        "domain:smartadserver.com", "domain:yieldmo.com", "domain:indexww.com",
        "domain:sharethrough.com", "domain:sonobi.com", "domain:gumgum.com", "domain:undertone.com",
        "domain:33across.com", "domain:media.net", "domain:revcontent.com", "domain:mgid.com",
        "domain:propellerads.com", "domain:popads.net", "domain:popcash.net", "domain:adcash.com",
        "domain:exoclick.com", "domain:exosrv.com", "domain:juicyads.com", "domain:trafficjunky.net",
        "domain:adroll.com", "domain:quantserve.com", "domain:scorecardresearch.com",
        "domain:comscore.com", "domain:nielsen.com", "domain:moatads.com", "domain:moatpixel.com",
        "domain:dianomi.com", "domain:zedo.com", "domain:adpone.com", "domain:adplexity.com",
        "domain:ad.gt", "domain:adcolony.com", "domain:admob.com", "domain:ads.yahoo.com",
        "domain:advertising.com", "domain:adtechus.com", "domain:adsafeprotected.com",
        "domain:doubleverify.com", "domain:adsafeprotected.com", "domain:sizmek.com",
        "domain:flashtalking.com", "domain:innovid.com", "domain:extreme-dm.com",
        // Мобильные рекламные SDK
        "domain:unityads.unity3d.com", "domain:applovin.com", "domain:applovin.net",
        "domain:vungle.com", "domain:chartboost.com", "domain:ironsrc.com", "domain:ironsrc.net",
        "domain:mopub.com", "domain:inmobi.com", "domain:inmobi.net", "domain:startapp.com",
        "domain:startappexchange.com", "domain:fyber.com", "domain:tapjoy.com", "domain:tapjoyads.com",
        "domain:adcolony.com", "domain:heyzap.com", "domain:leadbolt.com", "domain:appodeal.com",
        "domain:yandexadexchange.net", "domain:moengage.com", "domain:clevertap.com",
        "domain:branch.io", "domain:appsflyer.com", "domain:adjust.com", "domain:keen.io",
        "domain:amplitude.com", "domain:mixpanel.com", "domain:segment.io", "domain:segment.com",
        "domain:hotjar.com", "domain:hotjar.io", "domain:fullstory.com", "domain:luckyorange.com",
        "domain:crazyegg.com", "domain:mouseflow.com", "domain:inspectlet.com", "domain:clicktale.net",
        "domain:newrelic.com", "domain:nr-data.net", "domain:bugsnag.com", "domain:sentry-cdn.com",
        "domain:onesignal.com", "domain:pushwoosh.com", "domain:urbanairship.com",
        // Российские сети и счётчики
        "domain:an.yandex.ru", "domain:mc.yandex.ru", "domain:adfox.ru", "domain:adfox.yandex.ru",
        "domain:awaps.yandex.net", "domain:yandexadexchange.net", "domain:adriver.ru",
        "domain:adriver-cdn.ru", "domain:betweendigital.com", "domain:1dmp.io",
        "domain:ssp.sape.ru", "domain:sape.ru", "domain:luckyads.pro", "domain:admitad.com",
        "domain:top-fwz1.mail.ru", "domain:ad.mail.ru", "domain:rg.mail.ru", "domain:rb.mail.ru",
        "domain:top100.ru", "domain:st.top100.ru", "domain:counter.rambler.ru",
        "domain:advmaker.ru", "domain:traffic-media.co", "domain:traforet.com",
        "domain:virool.com", "domain:solvemedia.com", "domain:coinzilla.com",
        "domain:mediavine.com", "domain:adthrive.com", "domain:rjsads.com", "domain:bannersystem.com.ua",
        "domain:redtram.com", "domain:dmpxs.com",
        // Прочие трекеры и аналитика
        "domain:histats.com", "domain:statcounter.com", "domain:quantcast.com",
        "domain:chartbeat.com", "domain:parse.ly", "domain:kissmetrics.com", "domain:klaviyo.com",
        "domain:optimizely.com", "domain:crazyegg.com", "domain:usabilla.com", "domain:medallia.com",
        "domain:qualtrics.com", "domain:truthbeta.com", "domain:ads-twitter.com",
        "domain:static.ads-twitter.com", "domain:analytics.twitter.com", "domain:t.co",
        "domain:ads.linkedin.com", "domain:px.ads.linkedin.com", "domain:analytics.tiktok.com",
        "domain:ads.tiktok.com", "domain:ads.pinterest.com", "domain:analytics.reddit.com",
        "domain:events.redditmedia.com", "domain:ads.reddit.com", "domain:ads.youtube.com",
        "domain:youtube.creativeservice.ru", "domain:ads.twitch.tv", "domain:clientstream.reddit.com",
        "domain:scorecardresearch.com", "domain:voicefive.com", "domain:pedulum.com",
        //_push/поп-андер сети
        "domain:pushnami.com", "domain:pushcrew.com", "domain:pushengage.com",
        "domain:sendpulse.com", "domain:zeropark.com", "domain:clickadu.com",
        "domain:hilltopads.net", "domain:onclickalgo.com", "domain:onclckpprtnty.com",
        "domain:onclickperformance.com", "domain:onclickmega.com", "domain:rtb-platform.com",
        "domain:rtbmarketa.com", "domain:wads-api.com", "domain:zippler.io"
    )

    /** Домены в формате правил маршрутизации Xray. */
    fun rules(): List<String> = DOMAINS
}
