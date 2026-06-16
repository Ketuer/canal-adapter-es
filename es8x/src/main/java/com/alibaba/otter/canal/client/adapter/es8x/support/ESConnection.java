package com.alibaba.otter.canal.client.adapter.es8x.support;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import javax.net.ssl.SSLContext;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpHost;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.client.CredentialsProvider;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.apache.http.ssl.SSLContextBuilder;
import org.apache.http.ssl.SSLContexts;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestClientBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.alibaba.otter.canal.client.adapter.es.core.support.ESBulkRequest;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.ErrorCause;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import co.elastic.clients.elasticsearch.core.bulk.DeleteOperation;
import co.elastic.clients.elasticsearch.core.bulk.IndexOperation;
import co.elastic.clients.elasticsearch.core.bulk.UpdateOperation;
import co.elastic.clients.elasticsearch.indices.GetMappingResponse;
import co.elastic.clients.elasticsearch.indices.get_mapping.IndexMappingRecord;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.ElasticsearchTransport;
import co.elastic.clients.transport.rest_client.RestClientTransport;

/**
 * ES 连接器, 只支持 Rest 方式.
 */
public class ESConnection {

    private static final Logger logger = LoggerFactory.getLogger(ESConnection.class);

    private ElasticsearchClient  client;
    private ElasticsearchTransport transport;

    public ESConnection(String[] hosts, Map<String, String> properties) throws UnknownHostException{
        String caPath = properties.get("security.ca.path");
        if (StringUtils.isNotEmpty(caPath)) {
            connectEsWithCa(hosts, properties, caPath);
        } else {
            connectEsWithoutCa(hosts, properties);
        }
    }

    private void connectEsWithCa(String[] hosts, Map<String, String> properties, String caPath) {
        Path caCertificatePath = Paths.get(caPath);
        try (InputStream is = Files.newInputStream(caCertificatePath)) {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            Certificate trustedCa = factory.generateCertificate(is);
            KeyStore trustStore = KeyStore.getInstance("pkcs12");
            trustStore.load(null, null);
            trustStore.setCertificateEntry("ca", trustedCa);
            SSLContextBuilder sslContextBuilder = SSLContexts.custom().loadTrustMaterial(trustStore, null);
            final SSLContext sslContext = sslContextBuilder.build();

            RestClientBuilder restClientBuilder = createRestClientBuilder(hosts);
            String nameAndPwd = properties.get("security.auth");
            if (StringUtils.isNotEmpty(nameAndPwd) && nameAndPwd.contains(":")) {
                String[] nameAndPwdArr = nameAndPwd.split(":");
                final CredentialsProvider credentialsProvider = new BasicCredentialsProvider();
                credentialsProvider.setCredentials(AuthScope.ANY,
                    new UsernamePasswordCredentials(nameAndPwdArr[0], nameAndPwdArr[1]));
                restClientBuilder.setHttpClientConfigCallback(httpClientBuilder -> {
                    httpClientBuilder.setDefaultCredentialsProvider(credentialsProvider);
                    return httpClientBuilder.setSSLContext(sslContext);
                });
            } else {
                restClientBuilder.setHttpClientConfigCallback(httpClientBuilder -> httpClientBuilder
                    .setSSLContext(sslContext));
            }
            buildClient(restClientBuilder);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void connectEsWithoutCa(String[] hosts, Map<String, String> properties) {
        RestClientBuilder restClientBuilder = createRestClientBuilder(hosts);
        String nameAndPwd = properties.get("security.auth");
        if (StringUtils.isNotEmpty(nameAndPwd) && nameAndPwd.contains(":")) {
            String[] nameAndPwdArr = nameAndPwd.split(":");
            final CredentialsProvider credentialsProvider = new BasicCredentialsProvider();
            credentialsProvider.setCredentials(AuthScope.ANY,
                new UsernamePasswordCredentials(nameAndPwdArr[0], nameAndPwdArr[1]));
            restClientBuilder.setHttpClientConfigCallback(
                httpClientBuilder -> httpClientBuilder.setDefaultCredentialsProvider(credentialsProvider));
        }
        buildClient(restClientBuilder);
    }

    private RestClientBuilder createRestClientBuilder(String[] hosts) {
        HttpHost[] httpHosts = Arrays.stream(hosts).map(this::createHttpHost).toArray(HttpHost[]::new);
        return RestClient.builder(httpHosts);
    }

    private void buildClient(RestClientBuilder restClientBuilder) {
        RestClient restClient = restClientBuilder.build();
        this.transport = new RestClientTransport(restClient, new JacksonJsonpMapper());
        this.client = new ElasticsearchClient(transport);
    }

    public void close() {
        try {
            transport.close();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public TypeMapping getMapping(String index) {
        try {
            GetMappingResponse response = client.indices().getMapping(request -> request.index(index));
            Map<String, IndexMappingRecord> mappings = response.result();
            IndexMappingRecord mappingRecord = mappings.get(index);
            if (mappingRecord == null && !mappings.isEmpty()) {
                mappingRecord = mappings.values().iterator().next();
            }
            if (mappingRecord == null) {
                throw new IllegalArgumentException("Not found the mapping info of index: " + index);
            }
            return mappingRecord.mappings();
        } catch (ElasticsearchException e) {
            if (e.status() == 404) {
                throw new IllegalArgumentException("Not found the mapping info of index: " + index, e);
            }
            logger.error(e.getMessage(), e);
            return null;
        } catch (IOException e) {
            logger.error(e.getMessage(), e);
            return null;
        }
    }

    public ElasticsearchClient getClient() {
        return client;
    }

    public void setClient(ElasticsearchClient client) {
        this.client = client;
    }

    private HttpHost createHttpHost(String uriStr) {
        URI uri = URI.create(uriStr);
        if (!org.springframework.util.StringUtils.hasLength(uri.getUserInfo())) {
            return HttpHost.create(uri.toString());
        }
        try {
            return HttpHost.create(new URI(uri
                .getScheme(), null, uri.getHost(), uri.getPort(), uri.getPath(), uri.getQuery(), uri.getFragment())
                    .toString());
        } catch (URISyntaxException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static FieldValue toFieldValue(Object value) {
        if (value == null) {
            return FieldValue.NULL;
        }
        return FieldValue.of(value);
    }

    private static List<FieldValue> toFieldValues(Object value) {
        List<FieldValue> fieldValues = new ArrayList<>();
        if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) {
                fieldValues.add(toFieldValue(item));
            }
        } else if (value != null && value.getClass().isArray()) {
            int len = java.lang.reflect.Array.getLength(value);
            for (int i = 0; i < len; i++) {
                fieldValues.add(toFieldValue(java.lang.reflect.Array.get(value, i)));
            }
        } else {
            fieldValues.add(toFieldValue(value));
        }
        return fieldValues;
    }

    public static Query termQuery(String field, Object value) {
        return Query.of(query -> query.term(term -> term.field(field).value(toFieldValue(value))));
    }

    public static Query termsQuery(String field, Object value) {
        return Query.of(query -> query.terms(terms -> terms
            .field(field)
            .terms(termsField -> termsField.value(toFieldValues(value)))));
    }

    public static class ES8xBulkResponse implements ESBulkRequest.ESBulkResponse {

        private BulkResponse bulkResponse;

        public ES8xBulkResponse(BulkResponse bulkResponse){
            this.bulkResponse = bulkResponse;
        }

        @Override
        public boolean hasFailures() {
            return bulkResponse.errors();
        }

        @Override
        public void processFailBulkResponse(String errorMsg) {
            for (BulkResponseItem itemResponse : bulkResponse.items()) {
                if (itemResponse.error() == null) {
                    continue;
                }

                String failureMessage = buildFailureMessage(itemResponse);
                if (itemResponse.status() == 404) {
                    logger.error(failureMessage);
                } else {
                    throw new RuntimeException(errorMsg + failureMessage);
                }
            }
        }

        private String buildFailureMessage(BulkResponseItem itemResponse) {
            ErrorCause error = itemResponse.error();
            if (error == null) {
                return "";
            }
            String reason = error.reason();
            if (StringUtils.isEmpty(reason)) {
                reason = error.toString();
            }
            return "index=" + itemResponse.index() + ", id=" + itemResponse.id() + ", status="
                   + itemResponse.status() + ", error=" + reason;
        }
    }

    public class ES8xIndexRequest implements ESBulkRequest.ESIndexRequest {

        private String         index;
        private String         id;
        private String         routing;
        private Map<String, ?> source;

        public ES8xIndexRequest(String index, String id){
            this.index = index;
            this.id = id;
        }

        public ES8xIndexRequest setSource(Map<String, ?> source) {
            this.source = source;
            return this;
        }

        public ES8xIndexRequest setRouting(String routing) {
            this.routing = routing;
            return this;
        }

        private BulkOperation toBulkOperation() {
            IndexOperation<Object> operation = IndexOperation.of(indexOperation -> {
                indexOperation.index(index).id(id).document(source);
                if (StringUtils.isNotEmpty(routing)) {
                    indexOperation.routing(routing);
                }
                return indexOperation;
            });
            return new BulkOperation(operation);
        }
    }

    public class ES8xUpdateRequest implements ESBulkRequest.ESUpdateRequest {

        private String index;
        private String id;
        private String routing;
        private Map    source;
        private boolean docAsUpsert;

        public ES8xUpdateRequest(String index, String id){
            this.index = index;
            this.id = id;
        }

        public ES8xUpdateRequest setDoc(Map source) {
            this.source = source;
            return this;
        }

        public ES8xUpdateRequest setDocAsUpsert(boolean shouldUpsertDoc) {
            this.docAsUpsert = shouldUpsertDoc;
            return this;
        }

        public ES8xUpdateRequest setRouting(String routing) {
            this.routing = routing;
            return this;
        }

        private BulkOperation toBulkOperation() {
            UpdateOperation<Object, Object> operation = UpdateOperation.of(updateOperation -> {
                updateOperation.index(index).id(id).action(action -> action.doc(source).docAsUpsert(docAsUpsert));
                if (StringUtils.isNotEmpty(routing)) {
                    updateOperation.routing(routing);
                }
                return updateOperation;
            });
            return new BulkOperation(operation);
        }
    }

    public class ES8xDeleteRequest implements ESBulkRequest.ESDeleteRequest {

        private String index;
        private String id;

        public ES8xDeleteRequest(String index, String id){
            this.index = index;
            this.id = id;
        }

        private BulkOperation toBulkOperation() {
            DeleteOperation operation = DeleteOperation.of(deleteOperation -> deleteOperation.index(index).id(id));
            return new BulkOperation(operation);
        }
    }

    public class ESSearchRequest {

        private String  index;
        private Query   query;
        private Integer size;

        public ESSearchRequest(String index){
            this.index = index;
        }

        public ESSearchRequest setQuery(Query query) {
            this.query = query;
            return this;
        }

        public ESSearchRequest size(int size) {
            this.size = size;
            return this;
        }

        public SearchResponse<Map> getResponse() {
            SearchRequest request = SearchRequest.of(search -> {
                search.index(index);
                if (query != null) {
                    search.query(query);
                }
                if (size != null) {
                    search.size(size);
                }
                return search;
            });
            try {
                return client.search(request, Map.class);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
    }

    public class ES8xBulkRequest implements ESBulkRequest {

        private List<BulkOperation> operations;

        public ES8xBulkRequest(){
            operations = new ArrayList<>();
        }

        public void resetBulk() {
            operations = new ArrayList<>();
        }

        public ES8xBulkRequest add(ESIndexRequest esIndexRequest) {
            ES8xIndexRequest eir = (ES8xIndexRequest) esIndexRequest;
            operations.add(eir.toBulkOperation());
            return this;
        }

        public ES8xBulkRequest add(ESUpdateRequest esUpdateRequest) {
            ES8xUpdateRequest eur = (ES8xUpdateRequest) esUpdateRequest;
            operations.add(eur.toBulkOperation());
            return this;
        }

        public ES8xBulkRequest add(ESDeleteRequest esDeleteRequest) {
            ES8xDeleteRequest edr = (ES8xDeleteRequest) esDeleteRequest;
            operations.add(edr.toBulkOperation());
            return this;
        }

        public int numberOfActions() {
            return operations.size();
        }

        public ESBulkResponse bulk() {
            try {
                BulkResponse responses = client.bulk(BulkRequest.of(request -> request.operations(operations)));
                return new ES8xBulkResponse(responses);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
    }
}
