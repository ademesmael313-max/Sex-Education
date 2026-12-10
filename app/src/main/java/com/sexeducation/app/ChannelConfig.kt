package com.sexeducation.app

/**
 * The Telegram channel this app tracks.
 *
 * To point the app at a different channel, change CHANNEL_USERNAME here
 * (the part after t.me/) and rebuild.
 */
object ChannelConfig {
    const val CHANNEL_USERNAME = "Sex_educationo"

    /** e.g. https://t.me/Sex_educationo - opens in the Telegram app */
    const val CHANNEL_URL = "https://t.me/$CHANNEL_USERNAME"

    /** e.g. https://t.me/s/Sex_educationo - public web feed used to read posts */
    const val WEB_FEED_URL = "https://t.me/s/$CHANNEL_USERNAME"
}
