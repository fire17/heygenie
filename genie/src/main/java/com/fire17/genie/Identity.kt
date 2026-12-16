package com.fire17.genie

import android.content.Context
import android.util.Base64
import computer.iroh.SecretKey
import java.security.SecureRandom

   
                                                                              
                                                                           
   
class Identity private constructor(
    val secretKeyBytes: ByteArray,
    val nodeId: String,
    val pairingSecret: String,
) {
    companion object {
        private const val PREFS = "genie.identity"
        private const val K_SECRET = "secretKey"
        private const val K_PAIR = "pairing"

        fun loadOrCreate(context: Context): Identity {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

            val key = loadOrGenerateKey(prefs)
            val pairing = prefs.getString(K_PAIR, null) ?: run {
                val fresh = randomCode()
                prefs.edit().putString(K_PAIR, fresh).apply()
                fresh
            }
            return Identity(key.toBytes(), key.public().toString(), pairing)
        }

                                                                                                          
                                                                        
        fun rotatePairing(context: Context): Identity {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(K_PAIR, randomCode()).commit()
            return loadOrCreate(context)
        }

        private fun loadOrGenerateKey(prefs: android.content.SharedPreferences): SecretKey {
            prefs.getString(K_SECRET, null)?.let { stored ->
                try {
                    return SecretKey.fromBytes(Base64.decode(stored, Base64.NO_WRAP))
                } catch (_: Throwable) {                        }
            }
            val generated = SecretKey.generate()
            prefs.edit()
                .putString(K_SECRET, Base64.encodeToString(generated.toBytes(), Base64.NO_WRAP))
                .apply()
            return generated
        }

                                                                                        
        private fun randomCode(): String {
            val alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
            val rng = SecureRandom()
            return (1..6).map { alphabet[rng.nextInt(alphabet.length)] }.joinToString("")
        }
    }
}
