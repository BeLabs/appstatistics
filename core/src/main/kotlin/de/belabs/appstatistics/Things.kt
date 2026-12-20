package de.belabs.appstatistics

fun String?.takeIfNotBlank() = takeIf { it?.isNotBlank() == true }

fun <K, V> Map<K, V>.diff(newMap: Map<K, V>): MapDiff<K, V> {
  val modified = buildMap {
    for ((key, oldValue) in this@diff) {
      if (key in newMap) {
        val newValue = newMap.getValue(key)

        if (oldValue != newValue) {
          put(key, oldValue to newValue)
        }
      }
    }
  }

  return MapDiff(
    added = newMap.filterKeys { it !in this },
    removed = filterKeys { it !in newMap },
    modified = modified,
  )
}

@ConsistentCopyVisibility data class MapDiff<K, V> internal constructor(
  val added: Map<K, V>,
  val removed: Map<K, V>,
  val modified: Map<K, Pair<V, V>>,
)
