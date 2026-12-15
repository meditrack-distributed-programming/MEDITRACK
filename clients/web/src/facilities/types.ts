// Types written from the contract services/ms02-facilities/openapi.yaml. A change in the contract
// must be copied here.

export type CareLevel = 'PRIMARY' | 'SECONDARY' | 'TERTIARY'

export const careLevels: CareLevel[] = ['PRIMARY', 'SECONDARY', 'TERTIARY']

export interface Facility {
  id: string
  name: string
  networkId: string
  careLevel: CareLevel
  traumatologyEnabled: boolean
  active: boolean
}

/** The id is chosen by the administrator and never changes afterwards. */
export interface CreateFacilityRequest {
  id: string
  name: string
  networkId: string
  careLevel: CareLevel
  traumatologyEnabled: boolean
}

/** Only the fields that changed travel; at least one is needed and the id is never sent. */
export interface UpdateFacilityRequest {
  name?: string
  networkId?: string
  careLevel?: CareLevel
  traumatologyEnabled?: boolean
  active?: boolean
}

/** Every filter is optional. `active` defaults to true in the service. */
export interface FacilityFilters {
  active?: boolean
  traumatologyEnabled?: boolean
  networkId?: string
}
