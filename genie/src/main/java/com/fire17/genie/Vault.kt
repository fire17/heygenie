package com.fire17.genie

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

   
                                                                   
  
                                                                                            
                                                                                             
                                                                                            
                                                                                              
                                                    
  
                                                                                        
                                   
   
object Vault {

    private const val KEY = "genie-vault"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val IV_BYTES = 12

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                                                                                          
                                                                                             
                                                                      
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return gen.generateKey()
    }

                                                                    
    fun put(ctx: Context, name: String, plain: String): Boolean = try {
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val body = c.doFinal(plain.toByteArray())
                                                                                        
                                                                      
        File(ctx.filesDir, name).writeBytes(c.iv + body)
        true
    } catch (t: Throwable) {
        android.util.Log.w("GenieVault", "could not store $name: ${t.javaClass.simpleName}")
        false
    }

                                                                                
    fun get(ctx: Context, name: String): String? = try {
        val raw = File(ctx.filesDir, name).readBytes()
        val c = Cipher.getInstance(TRANSFORM).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES))
        }
        String(c.doFinal(raw, IV_BYTES, raw.size - IV_BYTES))
    } catch (_: Throwable) {
                                                                                           
                                                                                             
                                                                                    
        null
    }

    fun clear(ctx: Context, name: String) {
        try { File(ctx.filesDir, name).delete() } catch (_: Throwable) {}
    }
}
