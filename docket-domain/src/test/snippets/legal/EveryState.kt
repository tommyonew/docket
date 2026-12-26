package snippets

sealed interface Light

data object Red : Light

data object Green : Light

fun mayGo(light: Light): Boolean = when (light) {
    Red -> false
    Green -> true
}
