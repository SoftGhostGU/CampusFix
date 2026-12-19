package campus.service;

import campus.dto.AssetForm;
import campus.dto.OrderForm;
import campus.exception.ApiException;
import campus.repository.AssetRepository;
import campus.repository.SettingsRepository;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
public class AssetService {
    private final AssetRepository assets;
    private final SettingsRepository settings;

    public AssetService(AssetRepository assets, SettingsRepository settings) {
        this.assets = assets;
        this.settings = settings;
    }

    @Transactional
    public long save(Long id,AssetForm form) {
        require(form.code()!=null && form.code().matches("[A-Z0-9][A-Z0-9-]{2,23}"),BAD_REQUEST,"编号须为 3–24 位大写字母、数字或短横线");
        require(StringUtils.hasText(form.name()) && form.name().length()<=48 && StringUtils.hasText(form.room())
                && form.room().length()<=20, BAD_REQUEST,"请填写设备名称和房间号");
        require(form.state()!=null && Set.of("ACTIVE","PAUSED","RETIRED").contains(form.state()),BAD_REQUEST,"设备状态无效");
        boolean active = form.state().equals("ACTIVE");
        require(settings.labels("building",active).contains(form.building())
                && settings.labels("category",active).contains(form.category()),BAD_REQUEST,"请核对楼栋和故障类型是否可用");
        if (id == null) {
            require(active,BAD_REQUEST,"新设备应为启用状态");
            try { return assets.create(form); }
            catch (DuplicateKeyException ex) { throw new ApiException(CONFLICT,"设备编号已存在"); }
        }
        require(assets.edit(id,form),CONFLICT,"设备已变更或报废，请刷新后重试");
        return id;
    }

    public AssetRepository.Label lookup(String code,boolean lock) {
        return assets.available(code, lock).orElseThrow(() -> new ApiException(NOT_FOUND,"设备不存在或已停止报修，请核对编号"));
    }

    public void link(long id,OrderForm form) {
        var asset = lookup(form.assetCode(),true);
        require(asset.building().equals(form.building()) && asset.room().equals(form.room())
                && asset.category().equals(form.category()),CONFLICT,"设备位置或类型已变化，请重新查询设备");
        assets.link(id,asset.id());
    }

    public void inherit(long parent,long child) { assets.inherit(parent,child); }
}
