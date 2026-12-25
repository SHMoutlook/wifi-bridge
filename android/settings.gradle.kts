pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // 本机有一个全局 init.gradle 注入阿里云镜像到 project.repositories，
    // 用 FAIL_ON_PROJECT_REPOS 会直接构建失败，所以这里改为优先用项目级仓库
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "WiFiBridge"
include(":app")