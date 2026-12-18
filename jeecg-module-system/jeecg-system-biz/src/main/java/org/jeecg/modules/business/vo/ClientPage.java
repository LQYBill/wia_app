package org.jeecg.modules.business.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import org.jeecg.common.aspect.annotation.Dict;
import org.jeecg.modules.business.entity.ClientSku;
import org.jeecg.modules.business.entity.InvoiceEntity;
import org.jeecg.modules.business.entity.Shop;
import org.jeecgframework.poi.excel.annotation.Excel;
import org.jeecgframework.poi.excel.annotation.ExcelCollection;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.List;

/**
 * @Description: 客户
 * @Author: jeecg-boot
 * @Date: 2021-11-10
 * @Version: V1.2
 */
@Data
@ApiModel(value = "clientPage对象", description = "客户")
public class ClientPage {
    private Boolean smallPurchaseShippingFeeEnabled;

    /**
     * 主键
     */
    @ApiModelProperty(value = "主键")
    private java.lang.String id;
    /**
     * 创建人
     */
    @ApiModelProperty(value = "创建人")
    private java.lang.String createBy;
    /**
     * 创建日期
     */
    @JsonFormat(timezone = "GMT+2", pattern = "yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @ApiModelProperty(value = "创建日期")
    private java.util.Date createTime;
    /**
     * 更新人
     */
    @ApiModelProperty(value = "更新人")
    private java.lang.String updateBy;
    /**
     * 更新日期
     */
    @JsonFormat(timezone = "GMT+2", pattern = "yyyy-MM-dd HH:mm:ss")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @ApiModelProperty(value = "更新日期")
    private java.util.Date updateTime;
    /**
     * 姓
     */
    @Excel(name = "姓", width = 15)
    @ApiModelProperty(value = "姓")
    private java.lang.String surname;
    /**
     * 名
     */
    @Excel(name = "名", width = 15)
    @ApiModelProperty(value = "名")
    private java.lang.String firstName;
    /**
     * 简称
     */
    @Excel(name = "简称", width = 15)
    @ApiModelProperty(value = "简称")
    private java.lang.String internalCode;
    /**
     * 运费折扣
     */
    @Excel(name = "运费折扣", width = 15)
    @ApiModelProperty(value = "运费折扣")
    private java.math.BigDecimal shippingDiscount;
    /**
     * 账户余额
     */
    @Excel(name = "账户余额", width = 15)
    @ApiModelProperty(value = "账户余额")
    private java.math.BigDecimal balance;
    /**
     * 是否初始化余额
     */
    @Excel(name = "是否使用余额", width = 15, dicCode = "yn")
    @Dict(dicCode = "yn")
    @ApiModelProperty("是否使用余额")
    private java.lang.Boolean useBalance;
    /**
     * 是否显示余额
     */
    @Excel(name = "是否显示余额", width = 15, dicCode = "yn")
    @Dict(dicCode = "yn")
    @ApiModelProperty(value = "是否显示余额")
    private Boolean displayBalance;
    /**
     * 是否通過郵件接收發票
     */
    @Excel(name = "是否通過郵件接收發票", width = 15, dicCode = "yn")
    @Dict(dicCode = "yn")
    @ApiModelProperty(value = "是否通過郵件接收發票")
    private Boolean receiveInvoiceByEmail;
    /**
     * 是否活跃
     */
    @Excel(name = "是否活跃", width = 15, dicCode = "yn")
    @Dict(dicCode = "yn")
    @ApiModelProperty(value = "是否活跃")
    private java.lang.String active;

    @ExcelCollection(name = "店铺")
    @ApiModelProperty(value = "店铺")
    private List<Shop> shopList;
    @ExcelCollection(name = "客户名下SKU")
    @ApiModelProperty(value = "客户名下SKU")
    private List<ClientSku> clientSkuList;

    @ExcelCollection(name = "发票实体")
    @ApiModelProperty(value = "发票实体")
    private List<InvoiceEntity> invoiceEntityList;

    @ExcelCollection(name = "跟单销售IDs")
    @ApiModelProperty(value = "跟单销售IDs")
    private List<String> salespersonIds;

}
