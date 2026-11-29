package com.example.domain.analyzer

import com.example.domain.model.PassphraseGeneratorConfig
import java.security.SecureRandom

object WifiPassphraseGenerator {

  const val MIN_LENGTH = 8
  const val MAX_LENGTH = 63

  private const val UPPERCASE = "ABCDEFGHJKLMNPQRSTUVWXYZ"
  private const val LOWERCASE = "abcdefghijkmnopqrstuvwxyz"
  private const val DIGITS = "23456789"
  private const val SYMBOLS = "!@#%^&*-_=+?"

  private val secureRandom = SecureRandom()

  fun generate(config: PassphraseGeneratorConfig = PassphraseGeneratorConfig()): String {
    val targetLength = config.length.coerceIn(MIN_LENGTH, MAX_LENGTH)
    val selectedPools = buildList {
      if (config.includeUppercase) add(UPPERCASE)
      if (config.includeLowercase) add(LOWERCASE)
      if (config.includeNumbers) add(DIGITS)
      if (config.includeSymbols) add(SYMBOLS)
    }.ifEmpty { listOf(LOWERCASE) }

    val combinedPool = selectedPools.joinToString(separator = "")
    val chars = CharArray(targetLength)

    // Guarantee at least one character from each enabled pool
    var index = 0
    for (pool in selectedPools) {
      if (index < targetLength) {
        chars[index++] = pool[secureRandom.nextInt(pool.length)]
      }
    }

    while (index < targetLength) {
      chars[index++] = combinedPool[secureRandom.nextInt(combinedPool.length)]
    }

    // Fisher-Yates shuffle using SecureRandom
    for (i in targetLength - 1 downTo 1) {
      val j = secureRandom.nextInt(i + 1)
      val tmp = chars[i]
      chars[i] = chars[j]
      chars[j] = tmp
    }

    return String(chars)
  }
}
