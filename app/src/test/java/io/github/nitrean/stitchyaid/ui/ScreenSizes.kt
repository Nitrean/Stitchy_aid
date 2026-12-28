package io.github.nitrean.stitchyaid.ui

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A narrow, small phone: the least room the app has to work in. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-port-xhdpi")
class SmallPhoneScreenTest : ScreenTest("0-small-phone")

/** An ordinary phone, or a foldable phone folded shut. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w384dp-h832dp-port-xxhdpi")
class PhoneScreenTest : ScreenTest("1-phone")

/** An open foldable phone held upright (about the size of a Galaxy Z Fold's inner screen). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w690dp-h830dp-port-xxhdpi")
class FoldableScreenTest : ScreenTest("2-foldable")

/** An open foldable phone turned sideways. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w830dp-h690dp-land-xxhdpi")
class FoldableSidewaysScreenTest : ScreenTest("3-foldable-sideways")

/** A 10 to 11 inch tablet, sideways. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class TabletScreenTest : ScreenTest("4-tablet")

/** A tablet held upright. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1280dp-port-xhdpi")
class TabletUprightScreenTest : ScreenTest("5-tablet-upright")
