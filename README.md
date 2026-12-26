# VolmLib
Unified Utils

## Use it in a build

```groovy
repositories {
    maven { url = uri('https://jitpack.io') }
}

dependencies {
    implementation('com.github.VolmitSoftware.VolmLib:<module>:<version>')
}
```

For example `com.github.VolmitSoftware.VolmLib:volmlib-shared:1.0.0.0`. The current version is `volmLibVersion` in `gradle.properties`, and every version is a [tag](https://github.com/VolmitSoftware/VolmLib/tags) of this repository.

## Make a release

A version is four numbers and never changes once it is tagged. For the next one, 1.0.0.1 as an example:

1. Run `./bump.sh 1.0.0.1`. It writes the version here and in every plugin repository beside this one that has a `volmLibVersion` line, and lists the files it changed.
2. Commit and push VolmLib.
3. Tag that commit with the version, without a `v`: `git tag 1.0.0.1`, then `git push origin 1.0.0.1`.
4. On [jitpack.io](https://jitpack.io/#VolmitSoftware/VolmLib), press "Get it" beside the version and wait for the build.
5. Commit and push the plugins.
