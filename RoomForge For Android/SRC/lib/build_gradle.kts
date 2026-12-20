plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.chaquo.python") version "14.6.6"
}

chaquopy {
    defaultConfig {
        version = "3.04"
        pip {
            // Add numpy or trimesh here if your 3dmesh.py uses them
            // install("numpy")
        }
    }
}
