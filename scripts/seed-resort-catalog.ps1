[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [pscredential] $Credential,
    [string] $BackendUrl = 'http://localhost:8081/hotelhub'
)

$ErrorActionPreference = 'Stop'
$api = $BackendUrl.TrimEnd('/') + '/api'
$authHeaders = @{}

function Invoke-ResortApi {
    param(
        [string] $Path,
        [string] $Method = 'Get',
        [hashtable] $Body,
        [switch] $AllowMissing
    )
    $request = @{
        Uri = "$api/$Path"
        Method = $Method
        Headers = $authHeaders
        TimeoutSec = 15
        SkipHttpErrorCheck = $true
        StatusCodeVariable = 'httpStatus'
    }
    if ($PSBoundParameters.ContainsKey('Body')) {
        $request.ContentType = 'application/json; charset=utf-8'
        $request.Body = ConvertTo-Json -InputObject $Body -Compress -Depth 5
    }
    $response = Invoke-RestMethod @request
    if ($httpStatus -eq 404 -and $AllowMissing) { return $null }
    if ($httpStatus -ge 400 -or -not $response.success) {
        throw "$Method $Path (HTTP $httpStatus) $($response.message)"
    }
    return $response.data
}

$signedIn = Invoke-ResortApi 'auth/login' -Method Post -Body @{
    username = $Credential.UserName
    password = $Credential.GetNetworkCredential().Password
}
$authHeaders = @{ Authorization = "Bearer $($signedIn.accessToken)" }

$catalog = @(
    @{
        code = 'RESORT_VILLA_2PN'
        number = 'V-01'
        name = 'Villa ven biển 2 phòng ngủ'
        zoneId = '00000000-0000-4000-8000-000000000002'
        categoryCode = 'DLX'
        kind = 'VILLA'
        bedrooms = 2
        occupancy = 6
        price = 3200000
        area = 120
        view = 'OCEAN'
        image = '/hospitality/shore.webp'
        beds = '2 giường King'
        amenities = @('Không gian sinh hoạt chung', 'Sân hiên', 'Wi-Fi')
    },
    @{
        code = 'RESORT_BUNGALOW_1PN'
        number = 'B-03'
        name = 'Bungalow vườn 1 phòng ngủ'
        zoneId = '00000000-0000-4000-8000-000000000003'
        categoryCode = 'SUP'
        kind = 'BUNGALOW'
        bedrooms = 1
        occupancy = 2
        price = 1350000
        area = 42
        view = 'GARDEN'
        image = '/hospitality/room.webp'
        beds = '1 giường Queen'
        amenities = @('Hiên hướng vườn', 'Điều hòa', 'Wi-Fi')
    }
)

$zones = @(Invoke-ResortApi 'v1/resort-zones')
$categories = @(Invoke-ResortApi 'v1/room-categories')
$catalogActions = foreach ($entry in $catalog) {
    $zone = $zones | Where-Object { $_.id -eq $entry.zoneId -and $_.kind -eq 'STANDALONE' }
    $category = $categories | Where-Object code -EQ $entry.categoryCode
    if (-not $zone -or -not $category) {
        throw "Thiếu phân khu hoặc hạng phòng cần thiết cho $($entry.number)."
    }
    $type = Invoke-ResortApi "v1/room-types/code/$($entry.code)" -AllowMissing
    $room = Invoke-ResortApi "v1/rooms/number/$($entry.number)" -AllowMissing
    if ($type -and $type.lodgingKind -ne $entry.kind) {
        throw "Mã loại $($entry.code) đã thuộc hình thức lưu trú khác."
    }
    if ($room -and (-not $type -or $room.roomTypeId -ne $type.id -or $room.zoneId -ne $zone.id)) {
        throw "Mã $($entry.number) đã thuộc phòng hoặc căn khác."
    }
    [pscustomobject]@{ Entry = $entry; Zone = $zone; Category = $category; Type = $type; Room = $room }
}

foreach ($action in $catalogActions) {
    $entry = $action.Entry
    $type = $action.Type
    if (-not $type) {
        $type = Invoke-ResortApi 'v1/room-types' -Method Post -Body @{
            name = $entry.name
            code = $entry.code
            roomCategoryId = $action.Category.id
            lodgingKind = $entry.kind
            bedroomCount = $entry.bedrooms
            maxOccupancy = $entry.occupancy
            basePrice = $entry.price
            sizeM2 = $entry.area
            bedConfiguration = $entry.beds
            viewType = $entry.view
            description = "$($entry.name), đặt nguyên căn. Ảnh dùng để minh họa dữ liệu đồ án."
            coverImageUrl = $entry.image
            amenities = $entry.amenities
            active = $true
        }
    }
    $room = $action.Room
    $created = -not $room
    if ($created) {
        $room = Invoke-ResortApi 'v1/rooms' -Method Post -Body @{
            roomNumber = $entry.number
            roomTypeId = $type.id
            zoneId = $action.Zone.id
            floor = $null
            note = 'Căn mẫu dùng cho demo đồ án.'
            active = $true
        }
    }
    [pscustomobject]@{
        MaCan = $room.roomNumber
        PhanKhu = $room.zoneName
        LoaiChoO = $room.lodgingKind
        SoPhongNgu = $type.bedroomCount
        GiaMoiDem = $type.basePrice
        DaTaoMoi = $created
    }
}
