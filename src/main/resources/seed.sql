-- Demo data: three hotels, room types and rooms. Users are created by DemoData (passwords must be hashed in Java).
INSERT OR IGNORE INTO amenities (id, name) VALUES (1,'WiFi'),(2,'Pool'),(3,'Air conditioning'),(4,'Breakfast included'),(5,'Parking');
INSERT OR IGNORE INTO hotels (id,name,city,address,star_rating,description,status,policy_type,free_cancellation_hours,penalty_percent) VALUES
 (1,'Nile View Hotel','Cairo','Corniche El Nil, Cairo',5,'Riverside hotel with a pool and a rooftop restaurant.','ACTIVE','FLEXIBLE',24,10),
 (2,'Pyramids Inn','Giza','Pyramids Road, Giza',4,'Comfortable rooms close to the Giza plateau.','ACTIVE','MODERATE',72,50),
 (3,'Red Sea Resort','Hurghada','Sheraton Road, Hurghada',5,'Beach resort with all-inclusive options.','ACTIVE','STRICT',168,100);
INSERT OR IGNORE INTO hotel_amenities (hotel_id, amenity_id) VALUES (1,1),(1,2),(1,3),(2,1),(2,3),(2,5),(3,1),(3,2),(3,3),(3,4);
INSERT OR IGNORE INTO room_types (id,hotel_id,name,capacity,base_price_minor) VALUES
 (1,1,'Single',1,150000),(2,1,'Double',2,220000),(3,1,'Suite',4,450000),
 (4,2,'Double',2,120000),(5,2,'Family',4,200000),
 (6,3,'Double',2,300000),(7,3,'Suite',4,600000);
INSERT OR IGNORE INTO rooms (id,hotel_id,room_type_id,number,floor) VALUES
 (1,1,1,'101',1),(2,1,1,'102',1),(3,1,2,'201',2),(4,1,2,'202',2),(5,1,2,'203',2),(6,1,3,'301',3),
 (7,2,4,'11',1),(8,2,4,'12',1),(9,2,4,'13',1),(10,2,5,'21',2),(11,2,5,'22',2),
 (12,3,6,'A1',1),(13,3,6,'A2',1),(14,3,7,'B1',2);
INSERT OR IGNORE INTO extra_services (id,hotel_id,name,price_minor) VALUES (1,1,'Breakfast',25000),(2,1,'Airport pickup',60000),(3,2,'Laundry',15000);
INSERT OR IGNORE INTO promotions (id,hotel_id,code,discount_percent,valid_from,valid_to) VALUES (1,1,'WELCOME10',10,'2026-01-01','2026-12-31');
