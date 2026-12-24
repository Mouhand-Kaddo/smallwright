package dev.smallwright.agent;

import dev.smallwright.net.PublicAddress;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

public final class ModelProvider {
    public static final ModelProvider OPENROUTER =
            new ModelProvider("https://openrouter.ai/api/v1", "OpenRouter");

    static final int MAX_ADDRESS_CHARS = 300;

    public final String baseUrl;

    public final String label;

    private ModelProvider(String baseUrl, String label) {
        this.baseUrl = baseUrl;
        this.label = label;
    }

    public static ModelProvider openAiCompatible(String typed) {
        String address = typed == null ? "" : typed.trim();
        if (address.isEmpty() || address.length() > MAX_ADDRESS_CHARS)
            throw new IllegalArgumentException(
                    "Type the server's address, such as https://api.openai.com/v1.");
        if (!address.chars().allMatch(c -> c > 0x20 && c < 0x7f))
            throw new IllegalArgumentException(
                    "The address has a space or a character it can't hold.");
        URI uri;
        try {
            uri = new URI(address).normalize();
        } catch (URISyntaxException malformed) {
            throw new IllegalArgumentException("That is not a web address.");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()))
            throw new IllegalArgumentException("The address must start with https://.");
        if (uri.getRawUserInfo() != null)
            throw new IllegalArgumentException(
                    "Leave the name and password out of the address; the key goes in its own field.");
        if (uri.getRawQuery() != null || uri.getRawFragment() != null)
            throw new IllegalArgumentException("Leave out everything from ? or # on.");
        String host = uri.getHost();
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        if (host == null || host.isEmpty() || path.startsWith("/.."))
            throw new IllegalArgumentException("That is not a web address.");
        while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        int port = uri.getPort();
        return new ModelProvider(
                "https://"
                        + host.toLowerCase(Locale.ROOT)
                        + (port == -1 || port == 443 ? "" : ":" + port)
                        + path,
                "Model server");
    }

    public boolean isOpenRouter() {
        return this == OPENROUTER;
    }

    java.net.HttpURLConnection open(java.net.URL url) throws IOException {
        java.net.HttpURLConnection connection = (java.net.HttpURLConnection) url.openConnection();
        if (!isOpenRouter())
            ((javax.net.ssl.HttpsURLConnection) connection)
                    .setSSLSocketFactory(PublicAddress.SOCKETS);
        return connection;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ModelProvider
                && ((ModelProvider) other).isOpenRouter() == isOpenRouter()
                && ((ModelProvider) other).baseUrl.equals(baseUrl);
    }

    @Override
    public int hashCode() {
        return baseUrl.hashCode() * 31 + (isOpenRouter() ? 1 : 0);
    }
}
