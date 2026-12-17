package org.jeecg.modules.business.domain.api.mabang.doSearchSkuListNew;

import static org.jeecg.modules.business.domain.api.mabang.Request.REQUEST_DETAIL;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.jeecg.modules.business.domain.api.mabang.Response;

/**
 * Immutable object
 */
@Slf4j
@Getter
public class SkuListResponse extends Response {
    /**
     * Current page
     */
    private final String cursor;
    /**
     * Current page data
     */
    private final JSONArray data;

    private final JSONObject rawData;

    SkuListResponse(Code code, String cursor, JSONArray data, JSONObject rawData) {
        super(code);
        this.cursor = cursor;
        this.data = data;
        this.rawData = rawData;
    }

    /**
     * Make an instance by parsing json, it only checks validity of code.
     * if json is not valid, return null
     *
     * @param json the json to parse
     * @return Instance
     * @throws SkuListRequestErrorException if response code represents error.
     */
    public static SkuListResponse parse(JSONObject json) throws SkuListRequestErrorException {
        log.debug("Constructing a response by json.");
        if (json == null) throw new SkuListRequestErrorException("Mabang SKU lookup returned no response body");
        String code = json.getString("code");
        if (!Code.SUCCESS.value.equals(code))
            throw new SkuListRequestErrorException("Mabang SKU lookup failed (code=" + code + "): " + json.getString("message"));

        JSONObject data = json.getJSONObject("data");
        String cursor = data == null ? null : data.getString("nextCursor");
        JSONArray realData = data == null ? null : data.getJSONArray("data");
        if(realData != null) {
            REQUEST_DETAIL.debug("Constructed response: data contained {}", realData.size());
        }
        else {
            REQUEST_DETAIL.debug("Data is null");
        }
        return new SkuListResponse(Code.SUCCESS, cursor == null ? "" : cursor,
                realData == null ? new JSONArray() : realData, json);
    }


    public JSONObject getRawDate() {
        return rawData;
    }

    @Override
    public String toString() {
        return "SkuListResponse{" +
                ", data=" + data +
                '}';
    }
}
