<#include "components/header.ftl">

<tr><td style="padding:35px 0 15px;">您好，</td></tr>
<tr><td>威狮订单地址处理任务于 ${time?html} 结束。<#if failed>本次执行出现异常。</#if></td></tr>
<tr><td style="padding:15px 0;">
    <#if orders?size gt 0>
        本次共 ${orders?size} 个订单已合并备用地址或清空物流渠道。平台订单号如下：
        <ul style="text-align:left;">
            <#list orders as order><li>${order?html}</li></#list>
        </ul>
    <#else>
        本次已确认修改的订单数为 0。
    </#if>
</td></tr>

<#include "components/footer.ftl">
