package com.navercorp.pinpoint.web.webhook.dao;

import com.navercorp.pinpoint.web.webhook.model.WebhookSendInfo;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Objects;

@Repository
public class MysqlWebhookSendInfoDao implements WebhookSendInfoDao {
    private static final String NAMESPACE = WebhookSendInfoDao.class.getName() + ".";

    private final SqlSessionTemplate sqlSessionTemplate;

    public MysqlWebhookSendInfoDao(@Qualifier("sqlSessionTemplate") SqlSessionTemplate sqlSessionTemplate) {
        this.sqlSessionTemplate = Objects.requireNonNull(sqlSessionTemplate, "sqlSessionTemplate");
    }

    @Override
    public String insertWebhookSendInfo(WebhookSendInfo webhookSendInfo) {
        sqlSessionTemplate.insert(NAMESPACE + "insertWebhookSendInfo", webhookSendInfo);
        return webhookSendInfo.getWebhookSendInfoId();
    }

    @Override
    public void deleteWebhookSendInfo(WebhookSendInfo webhookSendInfo) {
        sqlSessionTemplate.insert(NAMESPACE + "deleteWebhookSendInfo", webhookSendInfo);
    }

    @Override
    public void deleteWebhookSendInfoByWebhookId(String webhookId) {
        sqlSessionTemplate.insert(NAMESPACE + "deleteWebhookSendInfoByWebhookId", webhookId);
    }

    @Override
    public void deleteWebhookSendInfoByRuleId(String ruleId) {
        sqlSessionTemplate.insert(NAMESPACE + "deleteWebhookSendInfoByRuleId", ruleId);
    }





    @Override
    public List<WebhookSendInfo> selectWebhookSendInfoByRuleId(String ruleId) {
        return sqlSessionTemplate.selectList(NAMESPACE + "selectWebhookSendInfoByRuleId", ruleId);
    }

}
