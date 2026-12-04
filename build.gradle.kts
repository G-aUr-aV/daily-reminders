buildscript {
    dependencies {
        // Keep AGP's provider, PKIX and utility jars on the same patched release.
        classpath(platform("org.bouncycastle:bc-jdk18on-bom:1.85"))
        constraints {
            add("classpath", "com.google.guava:guava:33.7.2-jre") {
                because("GHSA-xxph-c9ww-hj94")
            }
            add("classpath", "org.apache.commons:commons-lang3:3.18.0") {
                because("GHSA-j288-q9x7-2f5v")
            }
            add("classpath", "org.bitbucket.b_c:jose4j:0.9.6") {
                because("GHSA-3677-xxcr-wjqv")
            }
            add("classpath", "org.jdom:jdom2:2.0.6.1") {
                because("GHSA-2363-cqg2-863c")
            }
        }
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
    id("com.google.devtools.ksp") version "2.3.15" apply false
}

// Fail closed for packaging unless this fresh-development build is explicitly opted in.
apply(from = "tools/source_only.gradle")
