plugins {
    // Loads the convention plugin once for both projects; Spotless shares a build service.
    id("collab.java-conventions") apply false
}
