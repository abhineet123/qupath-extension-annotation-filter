plugins {
    id("qupath-conventions")
}

qupathExtension {
    name = "qupath-extension-annotation-filter"
    group = "abhineet"
    version = "0.1.0"
    description = "Filter annotations by name or ID"
    automaticModule = "qupath.ext.annotationfilter"
}

dependencies {
    implementation(libs.bundles.qupath)
}
