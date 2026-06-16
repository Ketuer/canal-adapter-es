package com.alibaba.otter.canal.client.adapter.es8x.test;

import com.alibaba.otter.canal.client.adapter.es8x.support.ESConnection;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.springframework.util.Assert;

import co.elastic.clients.elasticsearch._types.mapping.Property;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;

import java.net.UnknownHostException;
import java.util.HashMap;
import java.util.Map;

@Ignore
public class ESConnectionTest {

    ESConnection esConnection;

    @Before
    public void init() throws UnknownHostException {
        String[] hosts = new String[]{"127.0.0.1:9200"};
        Map<String, String> properties = new HashMap<>();
        properties.put("cluster.name", "elasticsearch");
        esConnection = new ESConnection(hosts, properties);
    }

    @Test
    public void test01() {
        TypeMapping mappingMetaData = esConnection.getMapping("mytest_user");

        Map<String, Property> esMapping = mappingMetaData.properties();
        for (Map.Entry<String, Property> entry : esMapping.entrySet()) {
            Property value = entry.getValue();
            if (value.isObject() || value.isNested()) {
                System.out.println(entry.getKey() + " object");
            } else {
                System.out.println(entry.getKey() + " " + value._kind().jsonValue());
                Assert.notNull(entry.getKey(), "null column name");
                Assert.notNull(value._kind().jsonValue(), "null column type");
            }
        }
    }
}
