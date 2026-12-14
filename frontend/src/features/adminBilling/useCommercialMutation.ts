import { useMutation, useQueryClient } from "@tanstack/react-query";

export function useCommercialMutation<T>(
  fn: (values: T) => Promise<unknown>,
  onDone?: () => void,
  workspaceId?: string,
) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: async () => {
      // Support, promotion and grant actions affect commercial summaries. Refresh that graph,
      // and the affected user's billing view when known; never invalidate unrelated research data.
      await Promise.all([
        client.invalidateQueries({ queryKey: ["admin", "billing"] }),
        client.invalidateQueries({ queryKey: ["admin", "payments"] }),
        ...(workspaceId
          ? [client.invalidateQueries({ queryKey: ["billing", workspaceId] })]
          : []),
      ]);
      onDone?.();
    },
  });
}
