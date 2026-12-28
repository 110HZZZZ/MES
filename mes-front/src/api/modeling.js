import request from './request'

// ---------- 产品 ----------
export const pageProducts = (pageNum = 1, pageSize = 20) =>
  request.get('/products', { params: { pageNum, pageSize } })
export const createProduct = (data) => request.post('/products', data)
export const updateProduct = (id, data) => request.put(`/products/${id}`, data)
export const deleteProduct = (id) => request.delete(`/products/${id}`)

// ---------- 机台 ----------
export const pageMachines = (pageNum = 1, pageSize = 20, status) =>
  request.get('/machines', { params: { pageNum, pageSize, status } })
export const createMachine = (data) => request.post('/machines', data)
export const changeMachineStatus = (id, status) =>
  request.put(`/machines/${id}/status`, { status })
export const updateMachineCapacity = (id, maxQty) =>
  request.put(`/machines/${id}/capacity`, null, { params: { maxQty } })
export const loadMachineRecipe = (id, recipeId) =>
  request.put(`/machines/${id}/recipe`, null, { params: { recipeId } })

// ---------- 机台组 ----------
export const listMachineGroups = () => request.get('/machine-groups')
export const getMachineGroup = (id) => request.get(`/machine-groups/${id}`)
export const createMachineGroup = (data) => request.post('/machine-groups', data)
export const addGroupItems = (id, machineIds) =>
  request.post(`/machine-groups/${id}/items`, { machineIds })
export const removeGroupItem = (id, machineId) =>
  request.post(`/machine-groups/${id}/items/${machineId}/remove`)

// ---------- 工艺路线 ----------
export const pageRoutes = (pageNum = 1, pageSize = 20, routeCode) =>
  request.get('/routes', { params: { pageNum, pageSize, routeCode } })
export const getRouteDetail = (id) => request.get(`/routes/${id}`)
export const createRoute = (data) => request.post('/routes', data)
export const updateRouteSteps = (id, steps) =>
  request.put(`/routes/${id}/steps`, { steps })
export const newRouteVersion = (routeCode) =>
  request.post(`/routes/${routeCode}/new-version`)

// ---------- 配方 ----------
export const pageRecipes = (pageNum = 1, pageSize = 20, productId) =>
  request.get('/recipes', { params: { pageNum, pageSize, productId } })
export const createRecipe = (data) => request.post('/recipes', data)
export const updateRecipeDigest = (id, recipeName, paramDigest) =>
  request.put(`/recipes/${id}`, { recipeName, paramDigest })
export const newRecipeVersion = (id) => request.post(`/recipes/${id}/new-version`)
