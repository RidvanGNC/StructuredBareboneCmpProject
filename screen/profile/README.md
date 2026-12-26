# Profile screen

Account, appearance (system, light, dark), language and sign-out, in grouped lists. Without accounts there is no
account to show and no sign-out row; a guest gets a sign-in button instead. The refresh button asks the server for the account again, which
also brings changed permissions. Sign-out is a callback: the app shell owns the
session and ends it through `SessionManager`. Features add sections above it (`AppSlot.PROFILE`).

Accent colors and a change-password flow are product choices and are not included.
