package org.jebol.extension.postgres;

import org.jebol.domain.host.CertificateMistrust;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

public final class JudgedTlsFactory extends SSLSocketFactory {

    private final HostRoute route;

    private final SSLSocketFactory factory;

    public JudgedTlsFactory(Properties info) throws GeneralSecurityException {
        route = HostRoute.from(info);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[]{new HostsTrust(route)}, null);
        factory = context.getSocketFactory();
    }

    @Override
    public Socket createSocket(Socket plain, String placeholder, int port, boolean closesPlain) throws IOException {
        route.markEncrypted();
        String name = route.network().asciiHostName(route.host()).orElse(route.host());
        return new JudgedTlsSocket((SSLSocket) factory.createSocket(plain, name, port, closesPlain));
    }

    @Override
    public String[] getDefaultCipherSuites() {
        return factory.getDefaultCipherSuites();
    }

    @Override
    public String[] getSupportedCipherSuites() {
        return factory.getSupportedCipherSuites();
    }

    @Override
    public Socket createSocket(String host, int port) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localHost, int localPort) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Socket createSocket(InetAddress host, int port) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Socket createSocket(InetAddress host, int port, InetAddress localHost, int localPort) {
        throw new UnsupportedOperationException();
    }

    private static final class HostsTrust extends X509ExtendedTrustManager {

        private final HostRoute route;

        HostsTrust(HostRoute route) {
            this.route = route;
        }

        private void judge(X509Certificate[] chain) throws CertificateException {
            List<byte[]> encoded = new ArrayList<>(chain.length);
            for (X509Certificate each : chain) {
                encoded.add(each.getEncoded());
            }
            Optional<CertificateMistrust> mistrust = route.judge(encoded);
            if (mistrust.isPresent()) {
                throw new CertificateException(mistrust.get().explainTo(route.host()));
            }
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String keyExchange) throws CertificateException {
            judge(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String keyExchange, Socket socket)
                throws CertificateException {
            judge(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String keyExchange, SSLEngine engine)
                throws CertificateException {
            judge(chain);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String keyExchange) throws CertificateException {
            throw new CertificateException("no client is expected");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String keyExchange, Socket socket)
                throws CertificateException {
            throw new CertificateException("no client is expected");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String keyExchange, SSLEngine engine)
                throws CertificateException {
            throw new CertificateException("no client is expected");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}
