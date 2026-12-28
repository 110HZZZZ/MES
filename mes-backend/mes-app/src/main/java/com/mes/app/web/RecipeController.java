package com.mes.app.web;

import com.mes.common.api.ApiResponse;
import com.mes.modeling.dto.RecipeCreateRequest;
import com.mes.modeling.service.RecipeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/recipes")
@RequiredArgsConstructor
public class RecipeController {

    private final RecipeService recipeService;

    @GetMapping
    public ApiResponse<?> page(@RequestParam(defaultValue = "1") long pageNum,
                               @RequestParam(defaultValue = "20") long pageSize,
                               @RequestParam(required = false) Long productId) {
        return ApiResponse.ok(recipeService.page(pageNum, pageSize, productId));
    }

    @GetMapping("/{id}")
    public ApiResponse<?> getById(@PathVariable Long id) {
        return ApiResponse.ok(recipeService.getById(id));
    }

    @PostMapping
    public ApiResponse<Long> create(@Valid @RequestBody RecipeCreateRequest request) {
        return ApiResponse.ok(recipeService.create(request));
    }

    /** 仅允许修改名称与参数摘要；换产品/工序/版本 = 新建配方版本 */
    @PutMapping("/{id}")
    public ApiResponse<Void> updateDigest(@PathVariable Long id,
                                          @RequestBody Map<String, String> body) {
        recipeService.updateDigest(id, body.get("recipeName"), body.get("paramDigest"));
        return ApiResponse.ok();
    }

    /** 升版本：复制既有配方定义 */
    @PostMapping("/{id}/new-version")
    public ApiResponse<Long> newVersion(@PathVariable Long id) {
        return ApiResponse.ok(recipeService.newVersion(id));
    }
}
