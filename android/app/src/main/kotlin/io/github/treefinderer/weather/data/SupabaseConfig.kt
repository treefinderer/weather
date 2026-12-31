package io.github.treefinderer.weather.data

/** The website's config.js values. Both are public by design: RLS protects the data. */
internal object SupabaseConfig {
    const val URL = "https://fwgrmuchypcbhjzrifml.supabase.co"
    /** Where the links in confirmation and reset emails lead. The website finishes both. */
    const val WEBSITE = "https://treefinderer.github.io/weather/"
    const val ANON_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImZ3Z3JtdWNoeXBjYmhqenJpZm1sIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTI5NjQyNDMsImV4cCI6MjEwODU0MDI0M30.C7KkEXmjHS31WPdRRLSLdeyKM3o2UnYZPROC-z7uwQM"
}
