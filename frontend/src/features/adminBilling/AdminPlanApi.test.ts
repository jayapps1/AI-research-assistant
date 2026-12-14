import { afterEach, describe, expect, it, vi } from "vitest";
import { api } from "../../api/client";
import { adminApi } from "../../api/endpoints";
afterEach(() => vi.restoreAllMocks());
describe("Admin plan response integration", () => {
  it("unwraps server configuration pages for existing plan editors and selectors", async () => {
    const get = vi
      .spyOn(api, "get")
      .mockResolvedValueOnce({
        data: { content: [{ id: "basic" }], totalPages: 2 },
      })
      .mockResolvedValueOnce({
        data: { content: [{ id: "student" }], totalPages: 2 },
      });
    expect(await adminApi.plans()).toEqual([
      { id: "basic" },
      { id: "student" },
    ]);
    expect(get).toHaveBeenNthCalledWith(2, "/admin/subscription-plans", {
      params: { page: 1, size: 100 },
    });
  });
  it("accepts the legacy array response without losing configuration rows", async () => {
    vi.spyOn(api, "get").mockResolvedValue({ data: [{ id: "basic" }] });
    expect(await adminApi.plans()).toEqual([{ id: "basic" }]);
  });
});
