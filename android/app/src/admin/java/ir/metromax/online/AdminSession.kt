package ir.metromax.online

/** Keeps authentication only in memory; a plain class avoids accidentally printing secrets via toString. */
class AdminSession(
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtSeconds: Long,
)
