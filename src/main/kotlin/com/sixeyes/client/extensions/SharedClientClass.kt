package com.sixeyes.client.extensions

import org.slf4j.Logger
import org.slf4j.LoggerFactory

const val CLIENT_NAME: String = "Skint Client"
// Internal resource namespace (`assets/sixeyes/...`) kept intact so shaders, fonts and textures resolve properly.
const val CLIENT_ID: String = "sixeyes"

val LOGGER: Logger = LoggerFactory.getLogger(CLIENT_NAME)
