package org.jeecg.modules.business.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.format.annotation.DateTimeFormat;
import org.jeecgframework.poi.excel.annotation.Excel;
import org.jeecg.common.aspect.annotation.Dict;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

/**
 * @Description: 客户
 * @Author: jeecg-boot
 * @Date: 2021-11-10
 * @Version: V1.2
 */
@ApiModel(value = "client对象", description = "客户")
@Data
@TableName("client")
public class Client implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * 主键
     */
    @TableId(type = IdType.ASSIGN_UUID)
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
    private String surname;
    /**
     * 名
     */
    @Excel(name = "名", width = 15)
    @ApiModelProperty(value = "名")
    private String firstName;
    /**
     * 简称
     */
    @Excel(name = "简称", width = 15)
    @ApiModelProperty(value = "简称")
    private String internalCode;
    /**
     * 发票实体
     */
    @ApiModelProperty(value = "发票实体")
    @TableField(exist = false)
    private String invoiceEntity;

    @TableField(exist = false)
    private String invoiceEntityId;

    @TableField(exist = false)
    private List<InvoiceEntity> invoiceEntityList;
    /**
     * 邮箱
     */
    @ApiModelProperty(value = "邮箱")
    @TableField(exist = false)
    private String email;
    /**
     * 电话
     */
    @ApiModelProperty(value = "电话")
    @TableField(exist = false)
    private String phone;
    /**
     * 门牌号码
     */
    @ApiModelProperty(value = "门牌号码")
    @TableField(exist = false)
    private String streetNumber;
    /**
     * 街道名
     */
    @ApiModelProperty(value = "街道名")
    @TableField(exist = false)
    private String streetName;
    /**
     * 备用地址
     */
    @ApiModelProperty(value = "备用地址")
    @TableField(exist = false)
    private String additionalAddress;
    /**
     * 邮编
     */
    @ApiModelProperty(value = "邮编")
    @TableField(exist = false)
    private String postcode;
    /**
     * 城市
     */
    @ApiModelProperty(value = "城市")
    @TableField(exist = false)
    private String city;
    /**
     * 国家
     */
    @Dict(dictTable = "country", dicText = "name_en", dicCode = "name_en")
    @ApiModelProperty(value = "国家")
    @TableField(exist = false)
    private String country;
    /**
     * 货币
     */
    @ApiModelProperty(value = "货币")
    @TableField(exist = false)
    private String currency;
    /**
     * 运费折扣
     */
    @Excel(name = "运费折扣", width = 15)
    @ApiModelProperty(value = "运费折扣")
    private BigDecimal shippingDiscount;
    /**
     * 公司识别码类型
     */
    @ApiModelProperty(value = "公司识别码类型")
    @TableField(exist = false)
    private String companyIdType;
    /**
     * 公司识别码数值
     */
    @ApiModelProperty(value = "公司识别码数值")
    @TableField(exist = false)
    private String companyIdValue;
    /**
     * IOSS号码
     */
    @ApiModelProperty(value = "IOSS号码")
    @TableField(exist = false)
    private String iossNumber;
    /**
     * VAT代缴比例
     */
    @ApiModelProperty(value = "VAT代缴比例")
    @TableField(exist = false)
    private BigDecimal vatPercentage;
    /**
     * 是否活跃
     */
    @Excel(name = "是否活跃", width = 15, dicCode = "yn")
    @Dict(dicCode = "yn")
    @ApiModelProperty(value = "是否活跃")
    private String active;
    /**
     * 物流发票是否包含采购
     * */
    @Excel(name = "物流发票是否包含采购", width = 15)
    @ApiModelProperty(value = "物流发票是否包含采购")
    private java.lang.String isCompleteInvoice;
    /**
     * balance threshold before alert
     * */
    @Excel(name = "balance threshold before alert", width = 15)
    @ApiModelProperty(value = "balance threshold before alert")
    private java.math.BigDecimal balanceThreshold;
    /**
     * invoice in chronological order or first can invoice
     * */
    @Excel(name = "invoice in chronological order or first can invoice", width = 15)
    @ApiModelProperty(value = "invoice in chronological order or first can invoice")
    private java.lang.String isChronologicalOrder;

    /**
     * 是否使用余额
     */
    @Excel(name = "是否使用余额", width = 15, dicCode = "yn")
    @Dict(dicCode = "yn")
    @ApiModelProperty(value = "是否使用余额")
    private Boolean useBalance;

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

    @TableField(exist = false)
    @ApiModelProperty(value = "跟单销售ID列表")
    private List<String> salespersonIds;

    @TableField(exist = false)
    @ApiModelProperty(value = "跟单销售")
    private String salespersonNames;

    @Dict(dicCode = "yn")
    @ApiModelProperty(value = "所有采购方式是否收取小额采购境内运费")
    private Boolean smallPurchaseShippingFeeEnabled;

    public String fullName() {
        return firstName + " " + surname;
    }
}
