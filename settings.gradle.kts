plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "erp-common"

include(":erp-common-web", ":erp-common-security", ":erp-common-test-support", ":erp-common-querydsl", ":erp-common-redis", ":erp-common-kafka", ":erp-common-outbox", ":erp-common-inbox", ":erp-common-saga")
