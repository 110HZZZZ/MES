package com.mes.modeling.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mes.common.api.ErrorCode;
import com.mes.common.exception.BizException;
import com.mes.modeling.entity.Product;
import com.mes.modeling.mapper.ProductMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductMapper productMapper;

    public Page<Product> page(long pageNum, long pageSize) {
        return productMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<Product>().orderByAsc(Product::getId));
    }

    public Product getById(Long id) {
        Product product = productMapper.selectById(id);
        if (product == null) {
            throw new BizException(ErrorCode.DATA_NOT_FOUND, "产品不存在: " + id);
        }
        return product;
    }

    public Product create(Product product) {
        product.setId(null);
        try {
            productMapper.insert(product);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.DUPLICATE_CODE, "产品编码已存在: " + product.getProductCode());
        }
        return product;
    }

    public void update(Long id, Product patch) {
        Product product = getById(id);
        product.setProductName(patch.getProductName());
        productMapper.updateById(product);
    }

    public void delete(Long id) {
        getById(id);
        productMapper.deleteById(id);
    }
}
