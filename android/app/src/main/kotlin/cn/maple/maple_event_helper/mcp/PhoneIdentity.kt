package cn.maple.maple_event_helper.mcp

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.*
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.net.Inet4Address
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.util.Date

internal fun wifi(ctx:Context):String? {
    val cm=ctx.getSystemService(ConnectivityManager::class.java)
    val network=cm.activeNetwork ?: return null
    if(cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)!=true) return null
    return cm.getLinkProperties(network)?.linkAddresses?.map{it.address}
        ?.firstOrNull{it is Inet4Address && it.isSiteLocalAddress}?.hostAddress
}

// The CA's signing key never leaves AndroidKeyStore. The server key lives for one session.
internal object PhoneIdentity {
    private const val alias="maple-mcp-ca-v1"
    private val random=SecureRandom()
    private fun pem(name:String,bytes:ByteArray)="-----BEGIN $name-----\n"+
        Base64.encodeToString(bytes,Base64.NO_WRAP).chunked(64).joinToString("\n")+"\n-----END $name-----\n"
    private fun token()=Base64.encodeToString(ByteArray(32).also{random.nextBytes(it)},
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    @Synchronized fun credentials(ctx:Context,ip:String,reset:Boolean):Map<String,String>{
        require(wifi(ctx)==ip || (ip=="127.0.0.1" && !reset))
        val keys=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        val prefs=ctx.getSharedPreferences("mcp-private",Context.MODE_PRIVATE)
        if(!keys.containsAlias(alias)){
            val spec=KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).build()
            KeyPairGenerator.getInstance("EC","AndroidKeyStore").apply{initialize(spec)}.generateKeyPair()
            prefs.edit().clear().commit()
        }
        val secret=if(reset)token() else prefs.getString("bearer",null)?:token()
        val caKey=keys.getKey(alias,null) as PrivateKey
        val pub=keys.getCertificate(alias).publicKey
        val issuer=X500Name("CN=Maple Phone Private CA")
        val extensions=JcaX509ExtensionUtils()
        val now=System.currentTimeMillis()
        val from=Date(now-86400000L)
        val signer=JcaContentSignerBuilder("SHA256withECDSA")
        val ca=prefs.getString("pem",null) ?: run{
            val root=JcaX509v3CertificateBuilder(issuer,BigInteger(128,random),from,
                Date(now+3650L*86400000L),issuer,pub)
                .addExtension(Extension.basicConstraints,true,BasicConstraints(0))
                .addExtension(Extension.keyUsage,true,KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign))
                .addExtension(Extension.subjectKeyIdentifier,false,extensions.createSubjectKeyIdentifier(pub))
                .build(signer.build(caKey))
            pem("CERTIFICATE",root.encoded)
        }
        check(prefs.edit().putString("bearer",secret).putString("pem",ca).commit())
        val pair=KeyPairGenerator.getInstance("EC").apply{initialize(ECGenParameterSpec("secp256r1"))}.generateKeyPair()
        val leaf=JcaX509v3CertificateBuilder(issuer,BigInteger(128,random),from,
            Date(now+7L*86400000L),X500Name("CN=Maple Phone"),pair.public)
            .addExtension(Extension.basicConstraints,true,BasicConstraints(false))
            .addExtension(Extension.keyUsage,true,KeyUsage(KeyUsage.digitalSignature))
            .addExtension(Extension.extendedKeyUsage,false,ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth))
            .addExtension(Extension.authorityKeyIdentifier,false,extensions.createAuthorityKeyIdentifier(pub))
            .addExtension(Extension.subjectKeyIdentifier,false,extensions.createSubjectKeyIdentifier(pair.public))
            .addExtension(Extension.subjectAlternativeName,false,GeneralNames(GeneralName(GeneralName.iPAddress,ip)))
            .build(signer.build(caKey))
        return mapOf("ip" to ip, "cert" to pem("CERTIFICATE",leaf.encoded),
            "key" to pem("PRIVATE KEY",pair.private.encoded),"ca" to ca,"token" to secret)
    }
}
