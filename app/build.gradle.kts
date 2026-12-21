plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("com.chaquo.python") }
android {
 namespace = "org.tgws.android"
 compileSdk = 35
 defaultConfig {
  applicationId = "org.tgws.android"
  minSdk = 26
  targetSdk = 34
  versionCode = 3
  versionName = "0.3.0"
  ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
 }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
chaquopy { defaultConfig { version = "3.11"; pip { install("cryptography"); install("certifi"); install("httpx[http2]==0.28.1") } } }

dependencies { testImplementation("junit:junit:4.13.2") }
