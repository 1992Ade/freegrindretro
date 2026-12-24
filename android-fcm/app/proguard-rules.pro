# SpoofedContext decides when to present Grindr's identity by matching Firebase
# class names on the live stack trace (FirebaseInstallationServiceClient,
# com.google.firebase.messaging.Metadata, FirebaseMessaging). Obfuscation would
# rename those classes and the match would silently fail, so keep names intact.
-dontobfuscate
