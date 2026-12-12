import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import {
  createProjectMaterial,
  deleteMaterial,
  getMaterial,
  getMaterialAccessLink,
  listProjectMaterials,
  updateMaterial,
} from "@/services/api/materials-service";
import { queryKeys } from "@/services/api/query-keys";
import type { MaterialCreateInput, MaterialListParams, MaterialUpdateInput } from "@/services/api/types";

export function useProjectMaterialsQuery(
  projectId: string | undefined,
  params?: MaterialListParams,
) {
  const filterKey = JSON.stringify(params ?? {});

  return useQuery({
    queryKey: projectId ? [...queryKeys.materials(projectId), filterKey] : ["materials", "missing"],
    queryFn: () => listProjectMaterials(projectId ?? "", params),
    enabled: Boolean(projectId),
    refetchInterval: (query) => {
      const items = query.state.data?.items ?? [];
      return items.some((item) => item.parseStatus === "UPLOADED" || item.parseStatus === "PARSING")
        ? 3_000
        : false;
    },
  });
}

export function useCreateMaterialMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: MaterialCreateInput) => createProjectMaterial(input),
    onSuccess: async (material) => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.materials(material.projectId) });
      await queryClient.invalidateQueries({ queryKey: queryKeys.project(material.projectId) });
      queryClient.setQueryData(queryKeys.material(material.id), material);
    },
  });
}

export function useMaterialQuery(materialId: string | undefined) {
  return useQuery({
    queryKey: materialId ? queryKeys.material(materialId) : ["materials", "missing"],
    queryFn: () => getMaterial(materialId ?? ""),
    enabled: Boolean(materialId),
  });
}

export function useUpdateMaterialMutation(projectId: string | undefined) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: { materialId: string; data: MaterialUpdateInput }) =>
      updateMaterial(input.materialId, input.data),
    onSuccess: async (material) => {
      queryClient.setQueryData(queryKeys.material(material.id), material);
      await queryClient.invalidateQueries({
        queryKey: projectId ? queryKeys.materials(projectId) : ["materials"],
      });
      await queryClient.invalidateQueries({ queryKey: queryKeys.project(material.projectId) });
    },
  });
}

export function useDeleteMaterialMutation(projectId: string | undefined) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (materialId: string) => deleteMaterial(materialId),
    onSuccess: async () => {
      await queryClient.invalidateQueries({
        queryKey: projectId ? queryKeys.materials(projectId) : ["materials"],
      });
      if (projectId) {
        await queryClient.invalidateQueries({ queryKey: queryKeys.project(projectId) });
      }
    },
  });
}

export function useMaterialAccessLinkMutation() {
  return useMutation({
    mutationFn: (materialId: string) => getMaterialAccessLink(materialId),
  });
}
