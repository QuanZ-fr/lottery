-- Demo prizes of every kind, so local draws exercise the delivery provider (simulated in compose).
UPDATE award SET award_type = 4, award_content = 'Shipped to the winner' WHERE award_id IN ('1', '2');
UPDATE award SET award_type = 2, award_content = 'Redeem code sent by email' WHERE award_id = '3';
UPDATE award SET award_type = 3, award_content = '10 EUR voucher' WHERE award_id = '4';
